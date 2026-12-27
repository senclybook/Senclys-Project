package plan.sencly;

/** Integer limits and voltage isolation without any game instance or registries. */
public final class GridProtocolTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        int cases=0;
        for(int input=0;input<4;input++)for(int output=0;output<4;output++){
            for(int feeder=-1;feeder<=3;feeder++)for(int branch=0;branch<4;branch++){
                for(int tech=0;tech<=3;tech++){
                    int grade=GridProtocol.link(input,output,feeder,branch,tech);
                    boolean valid=Math.abs(input-output)==1&&input==feeder&&output==branch
                        &&tech>=input&&tech>=output;
                    check(grade==(valid?tech:0));
                    int nominal=GridPhysics.rating(branch);
                    int limit=GridPhysics.scaled(nominal,grade);
                    check(limit==GridPhysics.voltage(branch)*(8+grade));
                    check(limit>=nominal&&limit<nominal*2);
                    if(!valid)check(limit==nominal);
                    int base=branch==0?64_000:nominal*120;
                    int capacity=GridPhysics.scaled(base,grade);
                    check((long)capacity*nominal==(long)limit*base);
                    check(GridProtocol.reserve(capacity,50)==capacity/2);
                    check(GridProtocol.reserve(capacity,90)==capacity*9/10);
                    cases++;
                }
            }
        }
        check(GridProtocol.link(0,1,0,1,4)==0);
        check(GridProtocol.link(1,0,1,0,3)==3);
        check(GridPhysics.scaled(64000,3)==88000);
        check(GridPhysics.scaled(1000,1)==1125);
        check(GridProtocol.reserve(64000,0)==0);
        for(int band=0;band<4;band++)for(int grade=0;grade<=3;grade++){
            var meter=new GridPhysics.Meter(band);
            meter.protocol(grade);
            int limit=GridPhysics.voltage(band)*(8+grade);
            check(meter.rating==limit);
            for(int t=0;t<60;t++){
                meter.request(t,limit);
                meter.record(t,limit,limit);
                check(meter.heat==0&&meter.remaining(t)==0);
            }
            // Downgrading a live bus cannot free a second budget or erase its history.
            meter.protocol(0);
            check(meter.remaining(59)==0&&meter.used==limit);
            meter.advance(60);
            check(meter.heat==0&&meter.remaining(60)==GridPhysics.rating(band));
            for(int t=60;t<120;t++){
                meter.protocol(grade);
                meter.request(t,limit*2);
                meter.record(t,limit,limit);
            }
            meter.protocol(3);
            meter.advance(120);
            check(meter.tripUntil==220&&meter.remaining(219)==0);
            meter.protocol(0);
            check(meter.remaining(219)==0&&meter.remaining(220)==GridPhysics.rating(band));
        }
        System.out.println("SENCLY_PROTOCOL_PASS configurations="+cases);
    }
}
