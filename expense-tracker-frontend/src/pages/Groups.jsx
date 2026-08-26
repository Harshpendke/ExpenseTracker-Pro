import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import ConfirmDialog from "../components/common/ConfirmDialog";
import EmptyState from "../components/common/EmptyState";
import ErrorState from "../components/common/ErrorState";
import LoadingState from "../components/common/LoadingState";
import Modal from "../components/common/Modal";
import { createGroup, deleteGroup, getGroups } from "../services/groupService";
import { formatDateTime, getErrorMessage } from "../utils/format";

function Groups() {
  const [groups, setGroups] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [modalOpen, setModalOpen] = useState(false);
  const [name, setName] = useState("");
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);
  const [pendingDelete, setPendingDelete] = useState(null);
  const [deleting, setDeleting] = useState(false);

  const load = async () => {
    setLoading(true);
    setError("");
    try {
      const response = await getGroups();
      setGroups(response.data || []);
    } catch (err) {
      setError(getErrorMessage(err, "Failed to load groups"));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const handleCreate = async (event) => {
    event.preventDefault();
    setSaving(true);
    setFormError("");
    try {
      await createGroup({ name });
      setModalOpen(false);
      setName("");
      await load();
    } catch (err) {
      setFormError(getErrorMessage(err, "Unable to create group"));
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    setDeleting(true);
    try {
      await deleteGroup(pendingDelete.id);
      setPendingDelete(null);
      await load();
    } catch (err) {
      setError(getErrorMessage(err, "Unable to delete group"));
      setPendingDelete(null);
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h2>Groups</h2>
          <p>Shared expense groups you created on the backend.</p>
        </div>
        <button
          type="button"
          className="btn btn-primary"
          onClick={() => {
            setFormError("");
            setName("");
            setModalOpen(true);
          }}
        >
          Create group
        </button>
      </div>

      <div className="card">
        {loading ? (
          <LoadingState label="Loading groups..." />
        ) : error ? (
          <ErrorState message={error} onRetry={load} />
        ) : groups.length === 0 ? (
          <EmptyState
            title="No groups yet"
            message="Create a group to add members and shared expenses."
          />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Created by</th>
                  <th>Created</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {groups.map((group) => (
                  <tr key={group.id}>
                    <td>{group.name}</td>
                    <td>{group.createdByName || `User #${group.createdById}`}</td>
                    <td>{formatDateTime(group.createdAt)}</td>
                    <td>
                      <div className="row-actions">
                        <Link className="btn btn-secondary btn-sm" to={`/groups/${group.id}`}>
                          Open
                        </Link>
                        <button
                          type="button"
                          className="btn btn-danger btn-sm"
                          onClick={() => setPendingDelete(group)}
                        >
                          Delete
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {modalOpen && (
        <Modal title="Create group" onClose={() => setModalOpen(false)}>
          {formError && <p className="alert alert-error">{formError}</p>}
          <form onSubmit={handleCreate} className="form-grid">
            <div className="field">
              <label htmlFor="name">Group name</label>
              <input
                id="name"
                className="input"
                value={name}
                onChange={(e) => setName(e.target.value)}
                required
              />
            </div>
            <div className="form-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setModalOpen(false)}
              >
                Cancel
              </button>
              <button type="submit" className="btn btn-primary" disabled={saving}>
                {saving ? "Creating..." : "Create"}
              </button>
            </div>
          </form>
        </Modal>
      )}

      {pendingDelete && (
        <ConfirmDialog
          title="Delete group"
          message={`Delete group “${pendingDelete.name}”?`}
          loading={deleting}
          onCancel={() => setPendingDelete(null)}
          onConfirm={handleDelete}
        />
      )}
    </div>
  );
}

export default Groups;
