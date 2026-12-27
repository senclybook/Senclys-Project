package plan.sencly.multiblock;

/** All tiers, including movable caps and historical shells, relative to a controller. */
record SiteEnvelope(int left, int right, int low, int high, int front, int back) {
    static SiteEnvelope of(MultiblockBlueprint bp) {
        int a=0,b=0,c=0,d=0,e=0,f=0;
        var old = bp.historic();
        for (var variant : old == null || old == bp ? java.util.List.of(bp) : java.util.List.of(bp,old))
            for (int tier=1; tier<=variant.maxTiers(); tier++)
                for (var s : variant.slotsForTiers(tier)) {
                    a=Math.min(a,s.lx()); b=Math.max(b,s.lx());
                    c=Math.min(c,s.ly()); d=Math.max(d,s.ly());
                    e=Math.min(e,s.lz()); f=Math.max(f,s.lz());
                }
        return new SiteEnvelope(a,b,c,d,e,f);
    }

    int radius() { return Math.max(Math.max(-left,right),Math.max(-front,back)); }
    boolean contains(int dx, int dy, int dz) {
        return dy>=low && dy<=high && (inside(dx,dz) || inside(-dx,-dz) || inside(-dz,dx) || inside(dz,-dx));
    }
    private boolean inside(int x, int z) { return x>=left && x<=right && z>=front && z<=back; }
}
