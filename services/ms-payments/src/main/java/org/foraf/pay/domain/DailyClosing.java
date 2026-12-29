package org.foraf.pay.domain;

import java.util.List;

/** What a day collected and gave back. Cash is apart, so that it can be compared with the drawer. */
public record DailyClosing(Totals cash, Totals online, Totals total) {

    public record Totals(long collectedCents, long refundedCents) {

        public long balanceCents() {
            return collectedCents - refundedCents;
        }
    }

    public static DailyClosing of(List<Movement> movements) {
        return new DailyClosing(
                totals(movements.stream().filter(movement -> movement.method() == PaymentMethod.COUNTER).toList()),
                totals(movements.stream().filter(movement -> movement.method() == PaymentMethod.ONLINE).toList()),
                totals(movements));
    }

    private static Totals totals(List<Movement> movements) {
        return new Totals(sum(movements, Movement.Type.CHARGE), sum(movements, Movement.Type.REFUND));
    }

    private static long sum(List<Movement> movements, Movement.Type type) {
        return movements.stream().filter(movement -> movement.type() == type)
                .mapToLong(Movement::amountCents).sum();
    }
}
