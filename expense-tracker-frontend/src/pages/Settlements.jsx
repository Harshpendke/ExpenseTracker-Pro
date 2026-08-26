import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import EmptyState from "../components/common/EmptyState";
import ErrorState from "../components/common/ErrorState";
import LoadingState from "../components/common/LoadingState";
import { getGroups, getGroupSettlements } from "../services/groupService";
import { formatCurrency, getErrorMessage } from "../utils/format";

function Settlements() {
  const [groups, setGroups] = useState([]);
  const [groupId, setGroupId] = useState("");
  const [settlements, setSettlements] = useState([]);
  const [loadingGroups, setLoadingGroups] = useState(true);
  const [loadingSettlements, setLoadingSettlements] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    const loadGroups = async () => {
      setLoadingGroups(true);
      setError("");
      try {
        const response = await getGroups();
        const list = response.data || [];
        setGroups(list);
        if (list[0]) {
          setGroupId(String(list[0].id));
        }
      } catch (err) {
        setError(getErrorMessage(err, "Failed to load groups"));
      } finally {
        setLoadingGroups(false);
      }
    };

    loadGroups();
  }, []);

  useEffect(() => {
    if (!groupId) {
      setSettlements([]);
      return;
    }

    const loadSettlements = async () => {
      setLoadingSettlements(true);
      setError("");
      try {
        const response = await getGroupSettlements(groupId);
        setSettlements(response.data || []);
      } catch (err) {
        setError(getErrorMessage(err, "Failed to load settlements"));
      } finally {
        setLoadingSettlements(false);
      }
    };

    loadSettlements();
  }, [groupId]);

  const selectedGroup = groups.find((group) => String(group.id) === String(groupId));

  return (
    <div className="page">
      <div className="page-header">
        <div>
          <h2>Settlements</h2>
          <p>Balances calculated by the backend for each group.</p>
        </div>
      </div>

      {loadingGroups ? (
        <LoadingState label="Loading groups..." />
      ) : error && groups.length === 0 ? (
        <ErrorState message={error} />
      ) : groups.length === 0 ? (
        <div className="card">
          <EmptyState
            title="No groups"
            message="Create a group first to view settlements."
          />
        </div>
      ) : (
        <>
          <div className="toolbar">
            <select
              className="select"
              style={{ maxWidth: 280 }}
              value={groupId}
              onChange={(e) => setGroupId(e.target.value)}
            >
              {groups.map((group) => (
                <option key={group.id} value={group.id}>
                  {group.name}
                </option>
              ))}
            </select>
            {selectedGroup && (
              <Link to={`/groups/${selectedGroup.id}`} className="btn btn-secondary">
                Open group
              </Link>
            )}
          </div>

          <div className="card">
            {loadingSettlements ? (
              <LoadingState label="Loading settlements..." />
            ) : error ? (
              <ErrorState message={error} />
            ) : settlements.length === 0 ? (
              <EmptyState
                title="No settlements"
                message="The backend returned no who-owes-whom rows for this group."
              />
            ) : (
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>From</th>
                      <th>To</th>
                      <th>Amount</th>
                    </tr>
                  </thead>
                  <tbody>
                    {settlements.map((item, index) => (
                      <tr key={`${item.fromUser}-${item.toUser}-${index}`}>
                        <td>{item.fromUser}</td>
                        <td>{item.toUser}</td>
                        <td>{formatCurrency(item.amount)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </div>
  );
}

export default Settlements;
