package plan.sencly.stellaris;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import net.minecraft.nbt.CompoundTag;

/** Standalone binary-level contract. No server/world initialization or writes. */
public final class GalaxyNbtAudit {
    static final long WORLD=842017;
    private static CompoundTag identity() throws Exception {
        var tag=new CompoundTag();
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)) { StarterGalaxy.Identity.fresh(WORLD).write(out); }
        tag.putByteArray("Identity",bytes.toByteArray());
        return tag;
    }
    private static String result(CompoundTag tag) {
        try {
            var updated=GalaxyData.decode(tag,WORLD).save(new CompoundTag(),null);
            return "accepted:"+updated.getLong("FlightSeed");
        } catch(IllegalStateException refused) { return "rejected"; }
    }
    public static void main(String[] args) throws Exception {
        var absent=identity(); var zero=absent.copy(); var negative=absent.copy();
        var string=absent.copy(); var integer=absent.copy(); var compound=absent.copy();
        zero.putLong("FlightSeed",0L);
        negative.putLong("FlightSeed",-1L);
        string.putString("FlightSeed","0");
        integer.putInt("FlightSeed",123);
        compound.put("FlightSeed",new CompoundTag());
        System.out.println("AUDIT_GALAXY_NBT legacy="+result(absent)+" longZero="+result(zero)+" longNegative="+result(negative)
            +" string="+result(string)+" int="+result(integer)+" compound="+result(compound));
        if(args.length>0&&args[0].equals("--fixed")
            &&!(result(absent).equals("accepted:"+WORLD)&&result(zero).equals("accepted:0")&&result(negative).equals("accepted:-1")
                &&result(string).equals("rejected")&&result(integer).equals("rejected")&&result(compound).equals("rejected")))
            throw new AssertionError("wrong type accepted or legacy disrupted");
    }
}
