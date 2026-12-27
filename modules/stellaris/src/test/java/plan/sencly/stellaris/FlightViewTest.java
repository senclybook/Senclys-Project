package plan.sencly.stellaris;

public final class FlightViewTest {
    enum View { FIRST, BACK, FRONT }

    public static void main(String[] args) {
        var view = new FlightView<View>();
        for (View prior : View.values()) {
            for (View chosen : View.values()) {
                // Ignore an exit received before the first client frame of a very short ride.
                view.pilotStatus(false);
                assert view.update(true, prior, View.BACK) == View.BACK;
                assert view.update(true, chosen, View.BACK) == chosen;
                // The first tracking gap may even precede the jump notification.
                assert view.update(false, chosen, View.BACK) == chosen;
                view.pilotStatus(true);
                for (int i = 0; i < 80; i++) assert view.update(true, chosen, View.BACK) == chosen;
                // Warp can track a provisional replacement for several ticks, then lose it again.
                for (int gap : new int[]{1, 12, 51, 300}) {
                    for (int i = 0; i < gap; i++) assert view.update(false, chosen, View.BACK) == chosen;
                    for (int i = 0; i < 11; i++) assert view.update(true, chosen, View.BACK) == chosen;
                }
                view.pilotStatus(true);
                assert view.update(true, chosen, View.BACK) == chosen;
                // Exit packet before vanilla detach. No flicker while the old seat is still visible.
                view.pilotStatus(false);
                assert view.update(true, chosen, View.BACK) == chosen;
                assert view.update(false, chosen, View.BACK) == prior;
                assert view.update(false, chosen, View.BACK) == chosen;
                // Detach before the exit packet. Restore exactly once.
                assert view.update(true, prior, View.BACK) == View.BACK;
                assert view.update(false, chosen, View.BACK) == chosen;
                view.pilotStatus(false);
                assert view.update(false, chosen, View.BACK) == prior;
                // Logging out during transit cannot leak the old view into the next session.
                assert view.update(true, prior, View.BACK) == View.BACK;
                view.pilotStatus(true);
                assert view.reset() == prior;
                assert view.reset() == null;
            }
        }
        System.out.println("Camera: repeated tracking gaps, early and late dismount packets, F5, logout");
    }
}
