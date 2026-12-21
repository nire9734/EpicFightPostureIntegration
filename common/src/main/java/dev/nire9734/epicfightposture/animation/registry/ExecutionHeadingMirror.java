package dev.nire9734.epicfightposture.animation.registry;

/** Client-side data model only. Future SYNC adapter authenticates start and
 * routes to the exact observed pair. No local camera or entity yaw writes. */
public final class ExecutionHeadingMirror {
    private long epoch=-1,sequence;
    private PairExecutionSession.Identity identity;
    private ExecutionHeading.Angles angles;
    /** Monotonic connection-local start epoch. Older start packets cannot
     * replace new ownership even if delivery is delayed. */
    public boolean begin(long epoch,PairExecutionSession.Identity identity){
        if(identity==null||epoch<=this.epoch)return false;
        this.epoch=epoch;this.identity=identity;sequence=0;angles=null;return true;
    }
    public boolean apply(long epoch,PairExecutionSession.Update update){
        if(update==null||identity==null||epoch!=this.epoch||!identity.equals(update.identity())
                ||update.sequence()<=sequence)return false;
        switch(update.decision()){
            case PROCEED -> {
                var a=update.heading();
                if(update.state()!=PairExecutionSession.State.RUNNING||a==null
                        ||!valid(a.previousAttacker())||!valid(a.attacker())||!valid(a.previousVictim())||!valid(a.victim()))return false;
                angles=a;sequence=update.sequence();return true;
            }
            case RELEASE,ABORT_AND_RELEASE -> {
                if(update.state()!=PairExecutionSession.State.FINISHED&&update.state()!=PairExecutionSession.State.INTERRUPTED)return false;
                sequence=update.sequence();identity=null;angles=null;return true;
            }
            default -> {return false;}
        }
    }
    public record View(double attacker,double victim) {}
    public java.util.Optional<View> view(double partial){
        if(angles==null||!Double.isFinite(partial)||partial<0||partial>1)return java.util.Optional.empty();
        return java.util.Optional.of(new View(lerp(angles.previousAttacker(),angles.attacker(),partial),
                lerp(angles.previousVictim(),angles.victim(),partial)));
    }
    /** On disconnect; delayed packets from old connection are rejected by
     * transport/session routing, not by this newly initialized epoch. */
    public void reset(){epoch=-1;sequence=0;identity=null;angles=null;}
    private static double lerp(double a,double b,double f){return a+(b-a)*f;}
    private static boolean valid(double v){return Double.isFinite(v)&&Math.abs(v)<=11440;}
}
