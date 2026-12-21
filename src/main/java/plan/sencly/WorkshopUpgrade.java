package plan.sencly;

/**
 * Retiring paid work from 9640e10. Both controllers consumed inputs at completion.
 * Their old NBT did not store the coil or how many tower segments were active on
 * each tick. Return only electricity certain to have been paid, at the fastest
 * possible setting. Never carry ticks directly into a more expensive process.
 */
final class WorkshopUpgrade {
    private WorkshopUpgrade() {}

    static int fabrication(String id,int progress,int batch){
        int copies=Math.clamp(batch,1,2);
        return copies*switch(id){
            case "sencly:alloy_steel" -> paid(progress,160,40,2);
            case "sencly:charcoal_anode" -> paid(progress,80,32,2);
            case "sencly:flight_computer" -> paid(progress,140,80,1);
            case "sencly:logic_die" -> paid(progress,120,64,1);
            case "sencly:photon_film" -> paid(progress,140,96,1);
            case "sencly:photonic_core" -> paid(progress,160,96,1);
            case "sencly:processor_batch" -> paid(progress,100,64,1);
            case "sencly:quantum_core" -> paid(progress,220,160,1);
            case "sencly:silicon_boule" -> paid(progress,160,40,2);
            case "sencly:steel_batch" -> paid(progress,100,32,2);
            case "sencly:stellar_alloy" -> paid(progress,200,128,1);
            case "sencly:stellar_frame" -> paid(progress,160,160,1);
            case "sencly:superconducting_ring" -> paid(progress,160,120,1);
            case "sencly:warp_drive" -> paid(progress,200,128,1);
            case "sencly_stellaris:carrier_rocket" -> paid(progress,240,192,1);
            case "sencly_stellaris:dyson_casing" -> paid(progress,160,160,1);
            case "sencly_stellaris:logistics_drone" -> paid(progress,120,96,1);
            case "sencly_stellaris:logistics_vessel" -> paid(progress,240,144,1);
            case "sencly_stellaris:solar_sail" -> paid(progress,140,96,1);
            case "sencly_stellaris:titanium_alloy" -> paid(progress,140,72,2);
            case "sencly_stellaris:titanium_alloy_from_desh" -> paid(progress,100,64,2);
            case "sencly_stellaris:titanium_alloy_from_steel" -> paid(progress,120,64,2);
            default -> 0;
        };
    }

    private static int paid(int progress,int ticks,int rate,int speed){
        if(progress<=0||progress>=ticks)return 0;
        return Math.ceilDiv(progress,speed)*rate;
    }

    static int chemistry(String id,int progress,int carry){
        int duration=switch(id){
            case "photoresist",
                 "chem_circuit",
                 "chem_micro_crystal",
                 "refined_fuel",
                 "sulfur_extraction",
                 "coal_coking",
                 "rocket_fuel_synthesis" -> 100;
            case "organic_crystal",
                 "plastic_sheet",
                 "sulfuric_acid",
                 "titanium_acid_leach",
                 "desh_titanium_leach" -> 120;
            case "titanium_crystal","silicon_wafer" -> 140;
            case "slice_boule","graphene_exfoliation" -> 160;
            case "carbon_nanotube" -> 200;
            case "casimir_crystal" -> 240;
            case "annihilation_sphere" -> 300;
            case "strange_matter" -> 320;
            case "critical_photon" -> 360;
            case "antimatter_fuel_rod","antimatter" -> 400;
            default -> 0;
        };
        if(progress<0||progress>=duration||carry<0||carry>1)return 0;
        return Math.ceilDiv(progress*2+carry,5)*60;
    }
}
