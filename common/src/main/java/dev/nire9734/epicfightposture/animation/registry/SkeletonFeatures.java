package dev.nire9734.epicfightposture.animation.registry;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Immutable, loader-independent features derived from a server bind skeleton. */
public final class SkeletonFeatures {
    private static final double AFFINE_EPS = 1e-5;
    private static final double BASIS_EPS = 1e-8;
    private static final double MAX_WORLD_COMPONENT = 1e9;

    record Vec(double x, double y, double z) {
        Vec add(Vec v) { return new Vec(x + v.x, y + v.y, z + v.z); }
        Vec scale(double s) { return new Vec(x*s, y*s, z*s); }
        double dot(Vec v) { return x*v.x + y*v.y + z*v.z; }
        Vec cross(Vec v) { return new Vec(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x); }
        double length() { return Math.hypot(Math.hypot(x,y),z); }
        Vec unit() { return scale(1.0/length()); }
        boolean bounded() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                    && Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))) <= MAX_WORLD_COMPONENT;
        }
    }
    record Basis(Vec x, Vec y, Vec z) {
        static final Basis IDENTITY = new Basis(new Vec(1,0,0), new Vec(0,1,0), new Vec(0,0,1));
        Vec transform(Vec v) { return x.scale(v.x()).add(y.scale(v.y())).add(z.scale(v.z())); }
        Basis multiply(Basis b) { return new Basis(transform(b.x), transform(b.y), transform(b.z)); }
        Vec inverseTransform(Vec v) {
            double determinant=x.dot(y.cross(z));
            if (!valid() || !Double.isFinite(determinant) || determinant==0)
                throw new IllegalArgumentException("non-invertible basis");
            return new Vec(v.dot(y.cross(z))/determinant, v.dot(z.cross(x))/determinant,
                    v.dot(x.cross(y))/determinant);
        }
        double normalizedDeterminant() {
            Vec a=x.unit(), b=y.unit(), c=z.unit();
            return a.x()*(b.y()*c.z()-b.z()*c.y()) - a.y()*(b.x()*c.z()-b.z()*c.x())
                    + a.z()*(b.x()*c.y()-b.y()*c.x());
        }
        boolean valid() {
            return x.bounded() && y.bounded() && z.bounded()
                    && Math.min(x.length(), Math.min(y.length(), z.length())) >= BASIS_EPS
                    && Math.abs(normalizedDeterminant()) >= BASIS_EPS;
        }
    }
    record Node(String name, String parent, List<String> children, String shape,
                int depth, Vec edge, Vec position, Basis localBasis, Basis worldBasis) {}

    private final SkeletonProfile profile;
    private final Map<String,Node> nodes;
    private final String root;
    private final int leaves, maxDepth, maxBranching;
    private final boolean geometryValid;
    private final double extent;
    private final List<Integer> depthHistogram, branchingHistogram;

    private SkeletonFeatures(SkeletonProfile profile, Map<String,Node> nodes, String root,
                             int leaves, int maxDepth, int maxBranching, boolean geometryValid,
                             double extent, List<Integer> depthHistogram, List<Integer> branchingHistogram) {
        this.profile=profile; this.nodes=Map.copyOf(nodes); this.root=root; this.leaves=leaves;
        this.maxDepth=maxDepth; this.maxBranching=maxBranching; this.geometryValid=geometryValid;
        this.extent=extent; this.depthHistogram=List.copyOf(depthHistogram);
        this.branchingHistogram=List.copyOf(branchingHistogram);
    }

    public static SkeletonFeatures of(SkeletonProfile profile) {
        Objects.requireNonNull(profile);
        Map<String,SkeletonProfile.Bone> bones=new TreeMap<>();
        Map<String,List<String>> children=new TreeMap<>();
        String root=null;
        for (var bone:profile.bones()) {
            bones.put(bone.name(),bone); children.put(bone.name(),new ArrayList<>());
            if (bone.parent()==null) root=bone.name();
        }
        for (var bone:profile.bones()) if (bone.parent()!=null) children.get(bone.parent()).add(bone.name());
        Builder builder=new Builder(bones,children);
        builder.walk(root,0,Basis.IDENTITY,new Vec(0,0,0));
        return new SkeletonFeatures(profile,builder.nodes,root,builder.leaves,builder.depth,builder.branch,
                builder.valid,builder.extent,builder.depths,builder.branches);
    }

    private static final class Builder {
        final Map<String,SkeletonProfile.Bone> bones;
        final Map<String,List<String>> children;
        final Map<String,Node> nodes=new TreeMap<>();
        final List<Integer> depths=new ArrayList<>(), branches=new ArrayList<>();
        int leaves, depth, branch;
        double extent;
        boolean valid=true;
        Builder(Map<String,SkeletonProfile.Bone> bones, Map<String,List<String>> children) {
            this.bones=bones; this.children=children;
        }
        String walk(String name, int d, Basis parentBasis, Vec parentPosition) {
            var bone=bones.get(name); var m=bone.bindLocal(); var kids=List.copyOf(children.get(name));
            // EF OpenMatrix4f uses m30,m31,m32 for translation and mXY with X=column.
            Basis local=new Basis(new Vec(m.get(0),m.get(1),m.get(2)),
                    new Vec(m.get(4),m.get(5),m.get(6)),new Vec(m.get(8),m.get(9),m.get(10)));
            boolean affine=Math.abs(m.get(3))<=AFFINE_EPS && Math.abs(m.get(7))<=AFFINE_EPS
                    && Math.abs(m.get(11))<=AFFINE_EPS && Math.abs(m.get(15)-1)<=AFFINE_EPS;
            Basis world=parentBasis.multiply(local);
            Vec translation=new Vec(m.get(12),m.get(13),m.get(14));
            // Root displacement is not a body dimension; retain root orientation in world basis.
            Vec edge=d==0 ? new Vec(0,0,0) : parentBasis.transform(translation);
            Vec pos=parentPosition.add(edge);
            valid &= affine && local.valid() && world.valid() && translation.bounded() && edge.bounded() && pos.bounded();
            extent=Math.max(extent,pos.length());
            depth=Math.max(depth,d); branch=Math.max(branch,kids.size());
            increment(depths,d); increment(branches,kids.size());
            if(kids.isEmpty()) leaves++;
            List<String> signatures=new ArrayList<>();
            for(String child:kids) signatures.add(walk(child,d+1,world,pos));
            Collections.sort(signatures);
            String shape=hash(String.join(",",signatures));
            nodes.put(name,new Node(name,bone.parent(),kids,shape,d,edge,pos,local,world));
            return shape;
        }
        static void increment(List<Integer> values,int i) {
            while(values.size()<=i) values.add(0);
            values.set(i,values.get(i)+1);
        }
    }
    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    public String fingerprint(){return profile.fingerprint();}
    public int jointCount(){return nodes.size();}
    public int leaves(){return leaves;}
    public int maxDepth(){return maxDepth;}
    public int maxBranching(){return maxBranching;}
    public String topology(){return nodes.get(root).shape();}
    public boolean geometryValid(){return geometryValid && Double.isFinite(extent);}
    public double extent(){return extent;}
    public List<Integer> depthHistogram(){return depthHistogram;}
    public List<Integer> branchingHistogram(){return branchingHistogram;}
    String root(){return root;}
    Node node(String name){return nodes.get(name);}
}
