import { afterEach, describe, expect, it, vi } from 'vitest';
import { cellText, copyAsQuery, firstTableOf, filtersBody, parseConnectionString, quoteIdent, sqlParameterNames, testValueOf } from './databases';
import { apiService, ApiError } from './api';

afterEach(() => vi.unstubAllGlobals());

describe('filtersBody', () => {
  it('drops filters without a column and the value of the operators that take none', () => {
    expect(filtersBody([
      { column: 'status', op: 'eq', value: 'pago' },
      { column: '', op: 'eq', value: 'x' },
      { column: 'cpf', op: 'is_null', value: 'ignored' },
      { column: 'nome', op: 'contains' },
    ])).toEqual([
      { column: 'status', op: 'eq', value: 'pago' },
      { column: 'cpf', op: 'is_null' },
      { column: 'nome', op: 'contains', value: '' },
    ]);
  });
});

describe('copyAsQuery', () => {
  it('quotes the names and turns each filter into a :parameter', () => {
    const q = copyAsQuery({
      schema: 'public', table: 'pedidos', columns: ['id', 'status'], limit: 50, orderBy: 'criado_em', direction: 'desc',
      filters: [{ column: 'status', op: 'eq', value: 'pago' }],
    });
    expect(q.sql).toBe('SELECT "id", "status" FROM "public"."pedidos" WHERE "status" = :status ORDER BY "criado_em" DESC LIMIT 50');
    expect(q.params).toEqual({ status: 'pago' });
  });

  it('gives a repeated column a suffix and keeps the raw value of contains', () => {
    const q = copyAsQuery({
      schema: 'public', table: 'Pedidos', columns: [], limit: 10,
      filters: [
        { column: 'id', op: 'gte', value: '10' },
        { column: 'id', op: 'lt', value: '20' },
        { column: 'Nome do cliente', op: 'contains', value: 'ana' },
        { column: 'cpf', op: 'not_null' },
      ],
    });
    expect(q.sql).toBe('SELECT * FROM "public"."Pedidos" WHERE "id" >= :id AND "id" < :id_2 AND "Nome do cliente"::text ILIKE \'%\' || :Nome_do_cliente || \'%\' AND "cpf" IS NOT NULL LIMIT 10');
    expect(q.params).toEqual({ id: '10', id_2: '20', Nome_do_cliente: 'ana' });
  });

  it('doubles quotes inside names', () => {
    expect(quoteIdent('a"b')).toBe('"a""b"');
  });
});

describe('parseConnectionString', () => {
  it('splits the Supabase URI into the fields', () => {
    expect(parseConnectionString('postgresql://postgres.abcd:segredo@aws-0-sa-east-1.pooler.supabase.com:6543/postgres')).toEqual({
      host: 'aws-0-sa-east-1.pooler.supabase.com', port: 6543, database: 'postgres', user: 'postgres.abcd', password: 'segredo', supabase: true,
    });
  });

  it('decodes an escaped password and defaults the port and the database', () => {
    expect(parseConnectionString('  postgres://reader:p%40ss%3Aword@db.shop.test  ')).toEqual({
      host: 'db.shop.test', port: 5432, database: 'postgres', user: 'reader', password: 'p@ss:word', supabase: false,
    });
  });

  it('says why a text is not a postgres URI', () => {
    expect(parseConnectionString('host=db user=x')).toEqual({ error: expect.stringContaining('postgresql://') });
    expect(parseConnectionString('postgresql://db.shop.test/shop')).toEqual({ error: expect.stringContaining('no user') });
    expect(parseConnectionString('postgresql://a:%zz@db/x')).toEqual({ error: expect.stringContaining('escape') });
  });
});

describe('cellText', () => {
  it('shows null, JSON and plain values', () => {
    expect(cellText(null)).toBe('NULL');
    expect(cellText({ a: 1 })).toBe('{"a":1}');
    expect(cellText(12.5)).toBe('12.5');
  });
});

describe('table viewer calls', () => {
  it('sends the page, the order and the filters of the rows', async () => {
    const fetchMock = vi.fn().mockImplementation(async () => new Response(JSON.stringify({ columns: [], rows: [], limit: 50, offset: 50, has_more: false, truncated_cells: [], duration_ms: 1 }), { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);

    await apiService.listDbRows('fconn_1', 'public', 'Pedidos', {
      limit: 50, offset: 50, order_by: 'id', direction: 'desc', filters: [{ column: 'status', op: 'eq', value: 'pago' }],
    });

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/flow-connections/fconn_1/schemas/public/tables/Pedidos/rows');
    expect(init.method).toBe('POST');
    expect(JSON.parse(init.body)).toEqual({ limit: 50, offset: 50, order_by: 'id', direction: 'desc', filters: [{ column: 'status', op: 'eq', value: 'pago' }] });
  });

  it('reads the schema names and passes on the server message', async () => {
    vi.stubGlobal('fetch', vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ object: 'list', data: [{ name: 'public' }] }), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ error: { message: 'Only read statements are accepted', code: 'invalid_request' } }), { status: 400 })));

    expect(await apiService.listDbSchemas('fconn_1')).toEqual(['public']);
    const error = await apiService.runDbQuery('fconn_1', 'DELETE FROM t').catch((e) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error.message).toContain('Only read statements');
  });
});

describe('Run in the Postgres node', () => {
  it('finds the :parameters as the server does, once each, skipping casts, quotes and comments', () => {
    expect(sqlParameterNames(
      "select id, total::text, ':nope' as a, \"x:y\" from orders -- :comment\n where id = :id and status = :status /* :c */ or id = :id and d = $$ :d $$",
    )).toEqual(['id', 'status']);
    expect(sqlParameterNames('select 1')).toEqual([]);
  });

  it('fills a fixed value of the node and leaves an expression empty', () => {
    expect(testValueOf('pago')).toBe('pago');
    expect(testValueOf(42)).toBe('42');
    expect(testValueOf('{{msg.payload.id}}')).toBe('');
    expect(testValueOf(undefined)).toBe('');
  });

  it('sends the values as params only when there are some', async () => {
    const fetchMock = vi.fn().mockImplementation(async () => new Response(JSON.stringify({ columns: [], rows: [], truncated: false, truncated_cells: [], duration_ms: 1 }), { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);
    await apiService.runDbQuery('fconn_1', 'select :id', { id: '7' });
    await apiService.runDbQuery('fconn_1', 'select 1', {});
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({ sql: 'select :id', params: { id: '7' } });
    expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({ sql: 'select 1' });
  });
});

describe('firstTableOf', () => {
  it('finds the first table a SQL reads, for View tables', () => {
    expect(firstTableOf('SELECT "id" FROM "public"."pedidos" WHERE "status" = :status')).toEqual({ schema: 'public', table: 'pedidos' });
    expect(firstTableOf('select * from Pedidos p join clientes c on c.id = p.cliente_id')).toEqual({ schema: 'public', table: 'pedidos' });
    expect(firstTableOf('select * from vendas.itens')).toEqual({ schema: 'vendas', table: 'itens' });
    expect(firstTableOf("select 'from x' as t, * from (select 1) s join clientes c on true")).toEqual({ schema: 'public', table: 'clientes' });
    expect(firstTableOf('select * from generate_series(1, 3)')).toBeNull();
    expect(firstTableOf('select 1')).toBeNull();
  });
});
