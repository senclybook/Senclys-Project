package plan.sencly;

import java.util.*;

/** Each ring is a team project around one star. Coordinates and paid construction survive crew changes. */
public final class DysonLedger{
    public record Key(UUID team,int system,int ring){
        public Key{Objects.requireNonNull(team);}
    }
    public record Legacy(int sails,int launches,int nodes,int rockets){
        public boolean empty(){return sails<=0&&nodes<=0&&launches<=0&&rockets<=0;}
    }
    public static final class Node{
        public final int socket,anchor,cost;
        int paid;
        long serviced;
        boolean recovered;
        Node(int socket,int anchor,int cost,int paid,long service,boolean recovered){
            this.socket=socket;this.anchor=anchor;this.cost=cost;this.paid=paid;serviced=service;this.recovered=recovered;
        }
        public boolean built(){return paid==cost;}
        public int health(long operating){
            if(!built())return 0;
            long cycles=Math.max(0,operating-serviced)/DysonMath.SERVICE_INTERVAL;
            return 1000-100*(int)Math.min(cycles,5);
        }
        public int refund(){return recovered?0:paid/2;}
    }
    public record Quote(int socket,int anchor,int span,int cost,int paid){
        public int remaining(){return cost-paid;}
    }
    public static final class Ring{
        final int number,luminosity;
        final Map<Integer,Node> nodes=new TreeMap<>();
        final NavigableMap<Long,Integer> batches=new TreeMap<>();
        int radius,tilt,longitude,slots,sails,quota=64,issued,selected=-1,support=-1;
        long operating,launched,rockets,revision=1,designRevision=1;
        boolean enabled=true,replenish,extend;
        private int lastPower=-1;
        private long nextService=Long.MAX_VALUE;
        public Ring(int number,int luminosity){
            this.number=number;this.luminosity=luminosity;
            radius=DysonMath.nominalRadius(number);
            tilt=(number*37+19)%145-44;
            longitude=number*51%360;
            slots=DysonMath.sockets(radius);
        }
        void touch(){revision++;lastPower=-1;}
        void touchDesign(){designRevision++;touch();}
        public int slots(){return slots;}
        public int sails(){return sails;}
        public int built(){int count=0;for(var n:nodes.values())if(n.built())count++;return count;}
        public int capacity(){return DysonMath.capacity(radius,built(),luminosity);}
        public long life(){return DysonMath.lifetime(radius,luminosity);}
        public long nextExpiry(){return batches.isEmpty()?Long.MAX_VALUE:batches.firstKey()+life();}
        public boolean draw(int radius,int inclination,int phase){
            int center=DysonMath.nominalRadius(number);
            if(!nodes.isEmpty()||sails>0||Math.abs((long)center-radius)>16||inclination< -90||inclination>90)return false;
            this.radius=radius;tilt=inclination;longitude=Math.floorMod(phase,360);
            slots=DysonMath.sockets(radius);selected=support=-1;
            issued=0;quota=Math.min(quota,capacity());touchDesign();return true;
        }
        public void target(int count,boolean automatic){
            quota=Math.clamp(count,0,capacity());replenish=automatic;
            issued=sails;touchDesign();
        }
        public boolean canLaunch(boolean automatic){
            return enabled&&sails<capacity()&&sails<quota&&(issued<quota||replenish&&automatic);
        }
        public boolean launch(long time,boolean automatic){
            if(!canLaunch(automatic))return false;
            long epoch=Math.floorDiv(time,100)*100;
            batches.merge(epoch,1,Integer::sum);
            sails++;launched++;issued=Math.min(quota,issued+1);touch();return true;
        }
        public int expire(long now){
            int removed=0;
            while(nextExpiry()<=now&&!batches.isEmpty())removed+=batches.pollFirstEntry().getValue();
            if(removed>0){sails-=removed;touch();}
            return removed;
        }
        public int recoverSails(){
            int refund=sails/3;
            sails=quota=issued=0;batches.clear();replenish=false;touchDesign();return refund;
        }
        public int nearest(int socket){
            int best=-1,d=slots;
            for(var n:nodes.values())if(n.built()&&n.socket!=socket){
                int gap=DysonMath.span(n.socket,socket,slots);
                if(gap<d){best=n.socket;d=gap;}
            }
            return best;
        }
        public Quote quote(int socket,int anchor){
            if(socket<0||socket>=slots)return null;
            var actual=nodes.get(socket);
            if(actual!=null)return new Quote(socket,actual.anchor,actual.anchor<0?0:
                DysonMath.span(socket,actual.anchor,slots),actual.cost,actual.paid);
            if(nodes.isEmpty())anchor=-1;
            else if(anchor<0)anchor=nearest(socket);
            int d=0;
            if(!nodes.isEmpty()){
                Node root=nodes.get(anchor);
                if(root==null||!root.built()||anchor==socket)return null;
                d=DysonMath.span(socket,anchor,slots);
                if(d>Math.max(4,slots/8))return null;
            }
            return new Quote(socket,anchor,d,DysonMath.structureCost(radius,d,built()),0);
        }
        public boolean designate(int socket,int anchor,boolean keepExtending){
            var quote=quote(socket,anchor);
            if(quote==null||quote.remaining()<=0)return false;
            selected=socket;support=quote.anchor;extend=keepExtending;touchDesign();return true;
        }
        public Quote pending(){return quote(selected,support);}
        public boolean rocket(){
            var q=pending();
            if(!enabled||q==null||q.remaining()<1)return false;
            var n=nodes.computeIfAbsent(q.socket,k->new Node(k,q.anchor,q.cost,0,operating,false));
            n.paid++;rockets++;
            if(n.built()){
                n.serviced=operating;
                selected=support=-1;
                if(extend)for(int k=1;k<slots;k++){
                    int i=(q.socket+k)%slots;
                    var next=quote(i,-1);
                    if(next!=null&&next.remaining()>0){selected=i;support=next.anchor;break;}
                }
            }
            touch();return true;
        }
        public boolean repair(int socket){
            var n=nodes.get(socket);
            if(n==null||!n.built()||n.health(operating)==1000)return false;
            n.serviced=operating;touch();return true;
        }
        public int remove(int socket){
            var node=nodes.get(socket);
            if(node==null||nodes.values().stream().anyMatch(n->n.anchor==socket))return -1;
            nodes.remove(socket);
            if(selected==socket||support==socket)selected=support=-1;
            quota=Math.min(quota,capacity());touchDesign();return node.refund();
        }
        public int power(){
            if(!enabled)return 0;
            if(lastPower>=0&&operating<nextService)return lastPower;
            int maintained=0,links=0;
            nextService=Long.MAX_VALUE;
            for(var n:nodes.values())if(n.built()){
                maintained+=n.health(operating);
                if(n.anchor>=0)links++;
                int wear=(1000-n.health(operating))/100;
                if(wear<5)nextService=Math.min(nextService,n.serviced+DysonMath.SERVICE_INTERVAL*(wear+1));
            }
            lastPower=DysonMath.raw(radius,luminosity,sails,0,links)
                +(int)((long)maintained*luminosity*135/(1000L*radius));
            return lastPower;
        }
        public void used(){
            if(!enabled||nodes.isEmpty())return;
            if(++operating>=nextService)touch();
        }
    }
    final Map<Key,Ring> projects=new LinkedHashMap<>();
    final Map<UUID,Legacy> deferred=new LinkedHashMap<>();
    Legacy unowned=new Legacy(0,0,0,0);
    UUID adopter;

    public Ring open(UUID team,SectorAtlas.Star star,int number){
        if(team==null||star==null||number<0||number>=star.orbits())return null;
        return projects.computeIfAbsent(new Key(team,star.index(),number),k->new Ring(number,star.luminosity()));
    }
    public Ring get(UUID team,int system,int number){
        return team==null?null:projects.get(new Key(team,system,number));
    }
    public boolean adopt(UUID team,SectorAtlas.Star home,long time){
        if(team==null||home.index()!=0||unowned.empty()||adopter!=null||deferred.containsKey(team))return false;
        if(!restore(team,home,unowned,time))return false;
        adopter=team;unowned=new Legacy(0,0,0,0);return true;
    }
    /** Only an explicit migration may transfer a legacy balance. Reads never claim unowned work. */
    public boolean restore(UUID team,SectorAtlas.Star home,Legacy old,long time){
        if(team==null||home.index()!=0||old.sails<0||old.nodes<0)return false;
        for(int i=0;i<home.orbits();i++){
            var ring=get(team,0,i);
            if(ring!=null&&(!ring.nodes.isEmpty()||ring.launched>0||ring.rockets>0))return false;
        }
        int capacity=0;
        for(int i=0;i<home.orbits();i++)capacity+=DysonMath.sockets(DysonMath.nominalRadius(i));
        if(old.nodes>capacity||old.sails>DysonMath.capacity(DysonMath.nominalRadius(0),0,home.luminosity()))return false;
        int nodes=old.nodes;
        for(int i=0;i<home.orbits()&&(i==0||nodes>0);i++){
            var ring=open(team,home,i);int n=Math.min(nodes,ring.slots);
            for(int slot=0;slot<n;slot++)ring.nodes.put(slot,new Node(slot,slot-1,1,1,0,true));
            nodes-=n;
            if(i==0){
                ring.launched=Math.max(old.sails,old.launches);ring.rockets=Math.max(old.nodes,old.rockets);
                ring.sails=old.sails;ring.quota=old.sails;ring.issued=old.sails;
                if(old.sails>0)ring.batches.put(time,old.sails);
            }
            ring.touchDesign();
        }
        return true;
    }
}
