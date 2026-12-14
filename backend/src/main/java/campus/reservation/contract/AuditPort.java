package campus.reservation.contract;

/** Called inside the transaction that changes the audited object. */
public interface AuditPort {
    void record(Actor actor, String action, String targetType, long targetId, String reason);
}
