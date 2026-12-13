import Modal from "./Modal";

function ConfirmDialog({ title, message, onConfirm, onCancel, loading, error }) {
  return (
    <Modal title={title} onClose={onCancel}>
      {error && <p className="alert alert-error">{error}</p>}
      <p className="muted">{message}</p>
      <div className="form-actions">
        <button type="button" className="btn btn-secondary" onClick={onCancel}>
          Cancel
        </button>
        <button
          type="button"
          className="btn btn-danger"
          onClick={onConfirm}
          disabled={loading}
        >
          {loading ? "Please wait..." : "Confirm"}
        </button>
      </div>
    </Modal>
  );
}

export default ConfirmDialog;
