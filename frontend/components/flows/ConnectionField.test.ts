import { describe, expect, it } from 'vitest';
import { supabaseMethodFields, supabaseMethodOf } from '../../services/databases';
import { connectionBody, fromExported, fromConnectionString, pastedPassword, postgresPreset, supabasePreset, toForm } from './ConnectionField';

describe('Postgres connection form', () => {
  it('the Supabase button fills in the session pooler and keeps what was typed for it', () => {
    const empty = toForm(null);
    expect(supabasePreset(empty)).toEqual({
      provider: 'supabase', host: 'aws-0-<region>.pooler.supabase.com', port: '5432', database: 'postgres',
      pgUser: 'postgres.<project-ref>', sslMode: 'require', transactionPooler: false,
    });
    const typed = { ...empty, host: 'aws-1-sa-east-1.pooler.supabase.com', pgUser: 'postgres.abcd', database: 'app' };
    expect(supabasePreset(typed)).toMatchObject({ host: 'aws-1-sa-east-1.pooler.supabase.com', pgUser: 'postgres.abcd', database: 'app' });
  });

  it('going back to Postgres clears the untouched Supabase templates and keeps what was typed', () => {
    const empty = toForm(null);
    const preset = { ...empty, ...supabasePreset(empty), transactionPooler: true };
    expect(postgresPreset(preset)).toEqual({ provider: 'postgres', host: '', pgUser: '', transactionPooler: false });
    const typed = { ...preset, host: 'db.minha-empresa.com', pgUser: 'leitor' };
    expect(postgresPreset(typed)).toMatchObject({ host: 'db.minha-empresa.com', pgUser: 'leitor' });
  });

  it('a placeholder password from the dashboard is not taken as the password', () => {
    const uri = 'postgresql://postgres.abcd:[YOUR-PASSWORD]@aws-0-sa-east-1.pooler.supabase.com:5432/postgres';
    expect(fromConnectionString(uri)).not.toHaveProperty('secret');
    expect(pastedPassword(uri)).toBe('placeholder');
    expect(pastedPassword('postgresql://u:<password>@h/db')).toBe('placeholder');
    expect(pastedPassword('postgresql://u:YOUR_DATABASE_PASSWORD@h/db')).toBe('placeholder');
    expect(pastedPassword('postgresql://u:s3gr3d0@h/db')).toBe('taken');
    expect(pastedPassword('postgresql://u@h/db')).toBe('missing');
  });

  it('the Supabase connection methods keep the project ref and region', () => {
    const session = { host: 'aws-1-sa-east-1.pooler.supabase.com', pgUser: 'postgres.abcd' };
    expect(supabaseMethodOf(session.host, '5432')).toBe('session');
    expect(supabaseMethodFields('transaction', session)).toEqual({ host: 'aws-1-sa-east-1.pooler.supabase.com', port: '6543', pgUser: 'postgres.abcd', transactionPooler: true });
    const direct = supabaseMethodFields('direct', session);
    expect(direct).toEqual({ host: 'db.abcd.supabase.co', port: '5432', pgUser: 'postgres', transactionPooler: false });
    expect(supabaseMethodOf(direct.host, direct.port)).toBe('direct');
    // From the direct host back to a pooler: the ref stays, the region is a template to fill in
    expect(supabaseMethodFields('session', direct)).toEqual({ host: 'aws-0-<region>.pooler.supabase.com', port: '5432', pgUser: 'postgres.abcd', transactionPooler: false });
    expect(supabaseMethodOf('aws-1-sa-east-1.pooler.supabase.com', '6543')).toBe('transaction');
  });

  it('a pasted Supabase URI on 6543 fills the fields, the secret and the pooler', () => {
    expect(fromConnectionString('postgresql://postgres.abcd:segredo@aws-0-sa-east-1.pooler.supabase.com:6543/postgres')).toEqual({
      host: 'aws-0-sa-east-1.pooler.supabase.com', port: '6543', database: 'postgres', pgUser: 'postgres.abcd', secret: 'segredo',
      provider: 'supabase', sslMode: 'require', transactionPooler: true,
    });
  });

  it('an invalid text changes nothing and says why', () => {
    expect(fromConnectionString('not a uri')).toEqual({ error: expect.any(String) });
  });

  it('sends provider and transaction_pooler, and the password only when typed', () => {
    const form = { ...toForm(null), name: ' sb ', host: 'h', database: 'postgres', pgUser: 'postgres.abcd', provider: 'supabase' as const, transactionPooler: true };
    expect(connectionBody('postgres', form)).toEqual({
      name: 'sb', type: 'postgres',
      postgres: { host: 'h', port: 5432, database: 'postgres', username: 'postgres.abcd', ssl_mode: 'require', provider: 'supabase', transaction_pooler: true },
    });
    expect((connectionBody('postgres', { ...form, secret: 'pw' }).postgres as any).password).toBe('pw');
  });
});

describe('a connection from an imported file', () => {
  it('fills the form with what the file has, and nothing else', () => {
    expect(fromExported({ ref: 'fconn_1', name: 'Loja', type: 'postgres', nodes: ['pg_1'], exported: { id: 'fconn_1', name: 'Loja', type: 'postgres',
      postgres: { host: 'db.shop.test', port: 6543, database: 'loja', username: 'leitor', ssl_mode: 'require', provider: 'supabase', transaction_pooler: true } } }))
      .toEqual({ name: 'Loja', host: 'db.shop.test', port: '6543', database: 'loja', pgUser: 'leitor', sslMode: 'require', provider: 'supabase', transactionPooler: true });
    expect(fromExported({ ref: 'fconn_2', name: 'Orders', type: 'http', nodes: ['http_1'], exported: { id: 'fconn_2', name: 'Orders', type: 'http',
      http: { base_url: 'https://api.shop.test', auth: { type: 'header', username: null, header_name: 'X-Api-Key' }, headers: { Accept: 'application/json' } } } }))
      .toEqual({ name: 'Orders', baseUrl: 'https://api.shop.test', auth: 'header', username: '', headerName: 'X-Api-Key', headers: { Accept: 'application/json' } });
    expect(fromExported({ ref: 'fconn_3', name: 'Old', type: 'postgres', nodes: ['pg_1'], exported: null })).toEqual({ name: 'Old' });
  });
});
