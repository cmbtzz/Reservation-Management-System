package campus.reservation.contract;

/** Participates in the caller's transaction. A stale state must abort the transaction. */
public interface IReservationState {
    void updateStatus(long reservationId, ReservationStatus expected, ReservationStatus target);
}
