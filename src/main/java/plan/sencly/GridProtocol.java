package plan.sencly;

/** Integer protocol arithmetic shared by substations, buffers and the standalone tests. */
final class GridProtocol {
    private GridProtocol(){}
    static int link(int input,int output,int feeder,int branch,int unlocked){
        if(input!=feeder||output!=branch||Math.abs(input-output)!=1||Math.min(input,output)<0
                ||Math.max(input,output)>unlocked||unlocked<1||unlocked>3)return 0;
        return unlocked;
    }
    static int reserve(int capacity,int percent){
        return (int)((long)capacity*Math.clamp(percent,0,90)/100);
    }
}
