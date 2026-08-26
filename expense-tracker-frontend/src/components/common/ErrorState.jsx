function ErrorState({ message, onRetry }) {
  return (
    <div className="error-box">
      <p className="alert alert-error">{message}</p>
      {onRetry && (
        <button type="button" className="btn btn-secondary" onClick={onRetry}>
          Try again
        </button>
      )}
    </div>
  );
}

export default ErrorState;
