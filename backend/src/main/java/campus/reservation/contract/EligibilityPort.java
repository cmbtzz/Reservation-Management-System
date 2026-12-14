package campus.reservation.contract;

public interface EligibilityPort {
    boolean canReserve(long userId);
}
