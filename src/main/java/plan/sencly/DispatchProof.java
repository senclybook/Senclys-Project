package plan.sencly;

import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** The outer list requires all clauses. A clause accepts any of its alternatives. */
public record DispatchProof(List<List<String>> clauses){
    private static final Pattern KEY=Pattern.compile("(?:tech[.])?[a-z][a-z0-9_]{0,95}");
    // Only product facts are recoverable. A controller, a vessel or a matching event name
    // alone is never evidence of operating a machine, visiting a planet or moving a shipment.
    private static final Set<String> PRODUCTS=Set.of(
        "power_data","material_data","fabrication_data","routing_data","orbital_data","deep_space_data",
        "circuit","servo_motor","alloy_steel","plastic_sheet","micro_crystal","processor","pure_silicon",
        "silicon_boule","silicon_wafer","process_board","vector_motor","photoresist","logic_die","flight_computer",
        "shipyard","keel_section","propellant_tank","avionics_bay","thruster_pair","attitude_pack","heat_shield",
        "titanium_frame","photonic_core","maglev_motor","orbital_line","logistics_drone","warp_drive",
        "interstellar_tower","logistics_vessel","graviton_lens","superconducting_ring","space_warper",
        "birefringent_grain","phase_coil","stellar_alloy","solar_sail","critical_photon","antimatter",
        "antimatter_fuel_rod","artificial_star_core","steel_gear","press_ram","reinforced_frame","relay_board",
        "miner_mk2","timing_belt","power_spine","sealed_frame","sealed_manifold","focus_lens",
        "particle_container","graphene","casimir_crystal","cargo_brace","annihilation_sphere");

    public DispatchProof {
        clauses=clauses.stream().map(List::copyOf).toList();
    }
    public static DispatchProof read(String source){
        if(source.isBlank()||source.length()>256)return new DispatchProof(List.of());
        var result=new ArrayList<List<String>>();
        for(var clause:source.split("[+]",-1)){
            var choices=List.of(clause.split("[|]",-1));
            if(!choices.stream().allMatch(k->KEY.matcher(k).matches()))return new DispatchProof(List.of());
            result.add(choices);
        }
        return new DispatchProof(result);
    }
    /** Return the single fact a real stack can supply, or an empty string for event-only rules. */
    String inventoryEvent(String focus){
        if(clauses.size()!=1||clauses.getFirst().size()!=1)return "";
        String fact=clauses.getFirst().getFirst();
        boolean matches=switch(fact){
            // The first ingot keeps its historical furnace event. No freight ticket is issued.
            case "smelted" -> focus.equals("minecraft:iron_ingot");
            case "orbital_thruster","titanium_alloy" -> focus.equals("sencly_stellaris:"+fact);
            default -> PRODUCTS.contains(fact)&&focus.equals("sencly:"+fact);
        };
        return matches?fact:"";
    }
    String hintKey(String focus){
        if(!inventoryEvent(focus).isEmpty())return "quest.sencly.hint.item";
        // Keep AND / OR conditions together so a compound task never advertises just its first step.
        var key=new StringJoiner(".and.");
        for(var choices:clauses)key.add(String.join(".or.",choices));
        return "quest.sencly.hint."+key;
    }
    public boolean complete(Predicate<String> events,Predicate<String> known){
        for(var clause:clauses){
            boolean ok=false;
            for(var key:clause){
                if(key.startsWith("tech.")?known.test(key.substring(5)):events.test(key)){ok=true;break;}
            }
            if(!ok)return false;
        }
        return !clauses.isEmpty();
    }
}
