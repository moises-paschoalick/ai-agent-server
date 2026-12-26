import React, { useEffect } from 'react';
import { X } from 'lucide-react';

interface ModalProps {
    isOpen: boolean;
    onClose: () => void;
    title: string;
    children: React.ReactNode;
    /** Actions, always visible below the scrolling content. */
    footer?: React.ReactNode;
    /** Whether Esc closes the modal (default true). */
    closeOnEsc?: boolean;
}

const Modal: React.FC<ModalProps> = ({ isOpen, onClose, title, children, footer, closeOnEsc = true }) => {
    useEffect(() => {
        const handleEsc = (e: KeyboardEvent) => {
            if (e.key === 'Escape') onClose();
        };
        if (isOpen && closeOnEsc) {
            window.addEventListener('keydown', handleEsc);
        }
        return () => window.removeEventListener('keydown', handleEsc);
    }, [isOpen, onClose, closeOnEsc]);

    if (!isOpen) return null;

    return (
        <div role="dialog" aria-modal="true" aria-label={title} className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50 backdrop-blur-sm">
            <div className="bg-[#1e1e1e] border border-[#2d2d2d] rounded-lg shadow-xl w-full max-w-2xl max-h-[90vh] overflow-hidden flex flex-col">
                <div className="flex items-center justify-between p-4 border-b border-[#2d2d2d]">
                    <h2 className="text-lg font-bold text-white">{title}</h2>
                    <button
                        onClick={onClose}
                        aria-label="Close"
                        className="p-1 text-gray-400 hover:text-white hover:bg-[#2d2d2d] rounded transition"
                    >
                        <X className="w-5 h-5" />
                    </button>
                </div>
                <div className="flex-1 overflow-y-auto p-4">
                    {children}
                </div>
                {footer && <div className="shrink-0 p-4 border-t border-[#2d2d2d] bg-[#191919]">{footer}</div>}
            </div>
        </div>
    );
};

export default Modal;
