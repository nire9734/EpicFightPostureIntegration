package dev.nire9734.epicfightposture.animation.registry;

import java.io.*;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationEligibility.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.*;

/** Bounded transport-independent server snapshot protocol. No numeric asset
 * IDs, client selection, model uploading or new actual network channel. */
public final class AnimationEligibilitySync {
    private static final int VERSION=1,MAX_BYTES=16384,MAX_TEXT=512;
    public record Stream(UUID connection,long epoch,Stamp stamp,long catalogueRevision) {
        public Stream {
            Objects.requireNonNull(connection);Objects.requireNonNull(stamp);
            if(epoch<0||catalogueRevision<0)throw new IllegalArgumentException("invalid stream");
        }
    }
    public record Ref(Action action,Mode mode,String choiceDigest,String victimId,String victimSkeleton,
                      String victimClip,String attackerId,String attackerSkeleton,String attackerClip,
                      String registeredPair,String proofDigest) {
        public Ref {
            Objects.requireNonNull(action);Objects.requireNonNull(mode);
            if(!hash(choiceDigest)||!id(victimId)||!hash(victimSkeleton)||!hash(victimClip)||!hash(proofDigest))
                throw new IllegalArgumentException("invalid victim ref");
            if(action==Action.GUARD_BREAK){
                if(attackerId!=null||attackerSkeleton!=null||attackerClip!=null||registeredPair!=null)
                    throw new IllegalArgumentException("unexpected paired guard");
            }else if(!id(attackerId)||!hash(attackerSkeleton)||!hash(attackerClip)
                    ||(registeredPair!=null&&!id(registeredPair))||(registeredPair==null&&mode!=Mode.NATIVE))
                throw new IllegalArgumentException("invalid paired ref");
        }
    }
    public record Message(Stream stream,long sequence,Context context,boolean eligible,List<Ref> refs) {
        public Message {
            Objects.requireNonNull(stream);Objects.requireNonNull(context);
            if(sequence<=0||refs==null||refs.size()>3)throw new IllegalArgumentException("invalid sequence/ref count");
            refs=List.copyOf(refs);Set<Action> actions=EnumSet.noneOf(Action.class);
            for(var r:refs)if(!actions.add(r.action()))throw new IllegalArgumentException("duplicate action");
            if(eligible?(!context.known()||actions.size()!=3):!refs.isEmpty())throw new IllegalArgumentException("partial selection");
        }
    }
    /** Ineligible/unknown results send a removal, never a partial selection. */
    public static Message fromResult(Stream stream,long sequence,Result result){
        if(!stream.stamp().equals(result.stamp())||stream.catalogueRevision()!=result.catalogueRevision())
            throw new IllegalArgumentException("stale server decision");
        List<Ref> refs=new ArrayList<>();
        if(result.eligible())for(Action action:Action.values()){
            var s=result.actions().get(action).selection();var c=s.choice();var p=s.proof();
            refs.add(new Ref(action,p.mode(),c.digest(),c.victim().id(),c.victim().skeleton(),p.victimClip(),
                    c.attacker()==null?null:c.attacker().id(),c.attacker()==null?null:c.attacker().skeleton(),p.attackerClip(),
                    c.pair()==null?null:c.pair().typeId(),p.proofDigest()));
        }
        return new Message(stream,sequence,result.context(),result.eligible(),refs);
    }
    public static byte[] encode(Message m){
        try{
            var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);
            out.writeInt(VERSION);var s=m.stream();
            out.writeLong(s.connection().getMostSignificantBits());out.writeLong(s.connection().getLeastSignificantBits());
            out.writeLong(s.epoch());out.writeLong(s.stamp().generation());out.writeLong(s.stamp().revision());out.writeLong(s.catalogueRevision());
            out.writeLong(m.sequence());var c=m.context();source(out,c.target());source(out,c.executor());
            nullable(out,c.targetModel());nullable(out,c.executorModel());nullable(out,c.providerManifest());str(out,c.policy().name());
            out.writeBoolean(m.eligible());out.writeByte(m.refs().size());
            for(var r:m.refs()){
                str(out,r.action().name());str(out,r.mode().name());str(out,r.choiceDigest());str(out,r.victimId());
                str(out,r.victimSkeleton());str(out,r.victimClip());nullable(out,r.attackerId());nullable(out,r.attackerSkeleton());
                nullable(out,r.attackerClip());nullable(out,r.registeredPair());str(out,r.proofDigest());
            }
            out.flush();if(bytes.size()>MAX_BYTES)throw new IllegalArgumentException("payload budget");return bytes.toByteArray();
        }catch(IOException failure){throw new IllegalArgumentException("encoding",failure);}
    }
    public static Optional<Message> decode(byte[] bytes){
        if(bytes==null||bytes.length>MAX_BYTES)return Optional.empty();
        try{
            var in=new DataInputStream(new ByteArrayInputStream(bytes));
            if(in.readInt()!=VERSION)return Optional.empty();
            var stream=new Stream(new UUID(in.readLong(),in.readLong()),in.readLong(),new Stamp(in.readLong(),in.readLong()),in.readLong());
            long sequence=in.readLong();var context=new Context(source(in),source(in),nullable(in),nullable(in),nullable(in),Policy.valueOf(str(in)));
            boolean eligible=in.readBoolean();int n=in.readUnsignedByte();if(n>3)return Optional.empty();
            List<Ref> refs=new ArrayList<>();
            for(int i=0;i<n;i++)refs.add(new Ref(Action.valueOf(str(in)),Mode.valueOf(str(in)),str(in),str(in),str(in),str(in),
                    nullable(in),nullable(in),nullable(in),nullable(in),str(in)));
            if(in.available()!=0)return Optional.empty();
            return Optional.of(new Message(stream,sequence,context,eligible,refs));
        }catch(IOException|RuntimeException failure){return Optional.empty();}
    }
    /** Client verifies locally installed model/asset/provider evidence, never
     * chooses an alternate animation. Unknown local model -> no acceptance. */
    @FunctionalInterface public interface LocalVerifier {boolean matches(Context context,Ref ref);}
    public static final class Mirror {
        private final UUID connection;private Stream stream;private long last;private boolean desynced;
        private final Map<Context,Message> accepted=new LinkedHashMap<>(16,.75f,true);
        public Mirror(UUID connection){this.connection=Objects.requireNonNull(connection);}
        /** Only authenticated server handshake on the current connection. */
        public synchronized boolean begin(Stream next){
            if(next==null||!connection.equals(next.connection())||stream!=null&&(next.epoch()<=stream.epoch()
                    ||next.stamp().generation()<stream.stamp().generation()
                    ||next.stamp().generation()==stream.stamp().generation()&&next.stamp().revision()<stream.stamp().revision()
                    ||next.stamp().equals(stream.stamp())&&next.catalogueRevision()<stream.catalogueRevision()))return false;
            stream=next;last=0;desynced=false;accepted.clear();return true;
        }
        public synchronized boolean apply(Message m,LocalVerifier local){
            if(m==null||!m.stream().equals(stream)||desynced||m.sequence()<=last)return false;
            // Reliable ordered stream. A gap may have hidden removal for any key.
            if(m.sequence()!=last+1){desynced=true;accepted.clear();return false;}
            last=m.sequence();accepted.remove(m.context());
            if(!m.eligible())return true;
            try{
                if(local==null||!m.refs().stream().allMatch(ref->local.matches(m.context(),ref)))return false;
                accepted.put(m.context(),m);
                if(accepted.size()>512)accepted.remove(accepted.keySet().iterator().next());
                return true;
            }catch(RuntimeException|LinkageError failure){return false;}
        }
        public synchronized Optional<Message> get(Context c){return Optional.ofNullable(accepted.get(c));}
        public synchronized boolean needsResync(){return desynced;}
        public synchronized void invalidateLocalResources(){accepted.clear();desynced=true;}
    }
    private static void source(DataOutputStream out,Source s)throws IOException{str(out,s.entityId());str(out,s.patchClass());str(out,s.skeleton());}
    private static Source source(DataInputStream in)throws IOException{return new Source(str(in),str(in),str(in));}
    private static void str(DataOutputStream out,String s)throws IOException{
        if(!id(s))throw new IllegalArgumentException("text budget");out.writeUTF(s);
    }
    private static String str(DataInputStream in)throws IOException{
        String s=in.readUTF();if(!id(s))throw new IOException("invalid string");return s;
    }
    private static void nullable(DataOutputStream out,String s)throws IOException{out.writeBoolean(s!=null);if(s!=null)str(out,s);}
    private static String nullable(DataInputStream in)throws IOException{return in.readBoolean()?str(in):null;}
    private static boolean id(String s){return s!=null&&!s.isBlank()&&s.length()<=MAX_TEXT;}
    private static boolean hash(String s){return AnimationEvidenceDigest.valid(s);}
    private AnimationEligibilitySync(){}
}
