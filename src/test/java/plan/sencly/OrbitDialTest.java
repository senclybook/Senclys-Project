package plan.sencly;

/** Grid-scale changes must not make dense construction slots or layers unreachable. */
public final class OrbitDialTest {
    public static void main(String[] args) {
        int hits = 0;
        for (int sw : new int[]{320, 321, 344, 359, 398, 404, 512, 853})
            for (int sh = 240; sh <= 285; sh++)
                for (int slots : new int[]{36, 41, 47, 63, 78, 97, 114, 127, 128}) {
                    var d = new OrbitDial(sw, sh, slots);
                    assert d.left >= 3 && d.top >= 7;
                    assert d.formX + d.formWidth == d.width - 8 && d.formWidth >= 147;
                    assert d.socket(d.cx, d.cy) == -1;
                    assert d.socket(d.cx, 38) == -1;
                    assert d.socket(d.cx, d.height - 45) == -1;
                    for (int i = 0; i < slots; i++) {
                        assert d.x(i) - 5 >= 7 && d.x(i) + 5 < d.formX - 6;
                        assert d.y(i) - 5 >= 42 && d.y(i) + 5 < d.height - 45;
                        assert d.socket(d.x(i), d.y(i)) == i;
                        assert d.socket(d.x(i) + .5, d.y(i) + .5) == i;
                        hits++;
                    }
                    for (int count = 3; count <= 5; count++) {
                        assert d.layerX(count,count) < d.formX - 30;
                        for (int i = 0; i < count; i++) assert d.layerX(i+1,count) - d.layerX(i,count) >= 15;
                    }
                    for (int y = 48; y <= 154; y++) assert d.row(y + 16) >= d.row(y) + d.buttonHeight() + 2;
                    assert d.row(175) + d.buttonHeight() <= d.height - 35;
                }
        System.out.println("Orbit dial: " + hits + " painted node centres, 3-5 layers, compact and wide layouts");
    }
}
