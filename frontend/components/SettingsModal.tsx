import React from 'react';
import Modal from './Modal';
import ApiKeyPanel from './ApiKeyPanel';
import ProvidersPanel from './ProvidersPanel';

interface Props {
  isOpen: boolean;
  onClose: () => void;
  /** After a provider key is saved or removed. */
  onProvidersChanged: () => void;
}

/** Server settings: the keys of the LLM providers and the API key of this server. */
const SettingsModal: React.FC<Props> = ({ isOpen, onClose, onProvidersChanged }) => (
  <Modal isOpen={isOpen} onClose={onClose} title="Settings">
    <div className="space-y-8">
      <section className="space-y-3">
        <div>
          <h3 className="text-xs font-semibold text-gray-400 uppercase tracking-wider">LLM providers</h3>
          <p className="text-[11px] text-gray-500 mt-1">The keys this server uses to call the models. One is enough to start.</p>
        </div>
        <ProvidersPanel onChanged={onProvidersChanged} />
      </section>
      <ApiKeyPanel />
    </div>
  </Modal>
);

export default SettingsModal;
