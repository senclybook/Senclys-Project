package plan.sencly.stellaris;

public final class FlightViewTest {
    enum View { FIRST, BACK, FRONT }

    public static void main(String[] args) {
        var view = new FlightView<View>();
        var seat = new Object();
        for (View prior : View.values()) {
            assert view.update(seat, prior, View.BACK) == View.BACK;
            for (View chosen : View.values()) {
                // Request before the original seat disappears, followed by delayed tracking.
                view.transit(seat);
                for (int i = 0; i < 80; i++) assert view.update(seat, chosen, View.BACK) == chosen;
                for (int i = 0; i < 300; i++) assert view.update(null, chosen, View.BACK) == chosen;
                seat = new Object();
                assert view.update(seat, chosen, View.BACK) == chosen;
                // Immediately re-enter another dimension and receive the seat in the same tick.
                view.transit(seat);
                seat = new Object();
                assert view.update(seat, chosen, View.BACK) == chosen;
            }
            assert view.update(null, View.FIRST, View.BACK) == prior;
            assert view.update(seat, prior, View.BACK) == View.BACK;
            // A same-world jump may never untrack the ship. Explicit exit must still be immediate.
            view.transit(seat);
            view.finishTransit();
            assert view.update(null, View.FRONT, View.BACK) == prior;
            assert view.update(seat, prior, View.BACK) == View.BACK;
            view.transit(null);
            assert view.reset() == prior;
            assert view.update(null, View.FIRST, View.BACK) == View.FIRST;
        }
        System.out.println("Camera: F5 preserved through tracking gaps, immediate re-entry, dismount and logout");
    }
}
