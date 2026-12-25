// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A steep ruled strip can preserve shaft, ledger and beam evidence even when heads are merged. */
final class SlopedBeamRow {
    private SlopedBeamRow() {}
    record Head(int x, int y, int shaft, float strength) {}
    private record Mark(Head head, int step, int levels, boolean dotted) {}
    private record Row(List<Mark> notes, List<Integer> bridges, int restX) {}

    static final class Ink {
        final byte[] data;
        final int w, h;
        final float g, top;
        final int[] sum;
        Ink(byte[] raster, int w, int h, IsolatedStaffFrame.Frame frame) {
            this.w = w; this.h = h; this.g = frame.gap(); this.top = frame.top();
            this.data = new byte[raster.length]; java.util.Arrays.fill(data, (byte)255);
            for (int x = 0; x < w; x++) {
                int offset = Math.round(frame.slope() * (x - w * .5f));
                for (int y = Math.max(0, -offset); y < Math.min(h, h - offset); y++)
                    data[y*w+x] = raster[(y+offset)*w+x];
            }
            sum = new int[(w+1)*(h+1)];
            for (int y = 0; y < h; y++) {
                int row = 0;
                for (int x = 0; x < w; x++) {
                    row += dark(x,y,155) ? 1 : 0;
                    sum[(y+1)*(w+1)+x+1] = sum[y*(w+1)+x+1]+row;
                }
            }
        }
        int d(float value) { return Math.round(value*g); }
        boolean dark(int x,int y,int limit) {
            return x>=0 && x<w && y>=0 && y<h && (data[y*w+x]&255)<limit;
        }
        int box(int x0,int y0,int x1,int y1) {
            x0=Math.max(0,x0);y0=Math.max(0,y0);x1=Math.min(w-1,x1);y1=Math.min(h-1,y1);
            if(x0>x1||y0>y1)return 0;
            int stride=w+1;
            return sum[(y1+1)*stride+x1+1]-sum[y0*stride+x1+1]
                    -sum[(y1+1)*stride+x0]+sum[y0*stride+x0];
        }
        List<Head> heads(int left,int right) {
            var points=new ArrayList<Head>();
            int rx=d(.35f), ry=d(.23f), area=(2*rx+1)*(2*ry+1);
            for(int x=Math.max(left,d(1.5f));x<Math.min(right,w-d(1.5f));x++) {
                for(int y=Math.max(d(2),Math.round(top+.7f*g));y<Math.min(h-d(1.5f),top+7.3f*g);y++) {
                    float mass=(float)box(x-rx,y-ry,x+rx,y+ry)/area;
                    if(mass<.72f||!dark(x,y,155))continue;
                    int best=0, shaft=-1;
                    for(int u=x+d(.23f);u<=x+d(.83f);u++) {
                        int count=0;
                        for(int v=y-d(1.73f);v<y-d(.52f);v++) {
                            boolean ink=false;
                            for(int j=u-d(.12f);j<=u+d(.12f);j++)if(dark(j,v,190)){ink=true;break;}
                            if(ink)count++;
                        }
                        if(count>best){best=count;shaft=u;}
                    }
                    if(best<.8f*g||box(x-d(.29f),y-d(1.45f),x+d(.12f),y-d(.58f))>.285f*g*g)continue;
                    points.add(new Head(x,y,shaft,mass+.104f*best/g));
                    if(points.size()>10000)return List.of();
                }
            }
            points.sort(Comparator.comparingInt(Head::y).thenComparingDouble(Head::strength).reversed());
            var chosen=new ArrayList<Head>();
            for(var p:points) {
                if(chosen.stream().anyMatch(q->Math.abs(q.x-p.x)<.98f*g
                        ||Math.abs(q.shaft-p.shaft)<.7f*g&&Math.abs(q.x-p.x)<1.05f*g))continue;
                Head best=p;
                for(var q:points) if(Math.abs(q.shaft-p.shaft)<.52f*g&&Math.abs(q.x-p.x)<.87f*g
                        &&Math.abs(q.y-p.y)<.41f*g&&(q.strength>best.strength||q.strength==best.strength&&q.x>best.x))best=q;
                int total=0,count=0; for(var q:points)if(Math.abs(q.x-best.x)<=1&&Math.abs(q.y-best.y)<.45f*g&&q.strength>=best.strength-.01f){total+=q.y;count++;} if(count>0)best=new Head(best.x,Math.round((float)total/count),best.shaft,best.strength);
                chosen.add(best);
            }
            chosen.sort(Comparator.comparingInt(Head::x));
            return chosen;
        }
        int step(Head head) {
            float bottom=top+4*g, localGap=g;
            int scanLeft=Math.max(0,head.x-d(2.5f)),scanRight=Math.min(w-1,head.x+d(2.5f)),best=0;
            float initial=bottom;
            for(int y=Math.round(initial-d(.45f));y<=Math.round(initial+d(.45f));y++) {
                for(float gap=g*.92f;gap<=g*1.08f;gap+=.5f) {
                    int total=0,min=scanRight-scanLeft+1;
                    for(int j=0;j<5;j++) {
                        int row=Math.round(y-j*gap), strength=0;
                        for(int k=-1;k<=1;k++)strength=Math.max(strength,box(scanLeft,row+k,scanRight,row+k));
                        total+=strength;min=Math.min(min,strength);
                    }
                    if(min>=.33f*(scanRight-scanLeft)&&total+min>best){best=total+min;bottom=y;localGap=gap;}
                }
            }
            int peak=0;float center=0,count=0;
            for(int y=Math.round(bottom-d(.2f));y<=Math.round(bottom+d(.2f));y++) {
                int strength=box(scanLeft,y,head.x-d(.9f),y)+box(head.x+d(.9f),y,scanRight,y);
                if(strength>peak){peak=strength;center=y;count=1;}
                else if(strength==peak){center+=y;count++;}
            }
            if(peak>.45f*(scanRight-scanLeft)&&count>0)bottom=center/count;
            if(head.y-bottom<.55f*g)return Math.round(2*(bottom-head.y)/localGap);
            // Short, sloping ledger dashes can be compressed relative to staff spacing.
            // Count separately visible strokes above the head; only a proven spanning
            // line at its center changes the odd continuation space to an even step.
            int bands=0,previous=-100;
            for(int y=Math.round(bottom+.17f*g);y<head.y-d(.46f);y++) {
                int left=box(head.x-d(1),y,head.x-d(.18f),y);
                int right=box(head.x+d(.18f),y,head.x+d(1),y);
                int total=box(head.x-d(1),y,head.x+d(1),y);
                if(total<d(.87f)||left<d(.12f)||right<d(.17f))continue;
                if(y-previous>d(.12f))bands++;
                previous=y;
            }
            if(bands>3)return 99;
            boolean through=false;
            for(int y=head.y-d(.18f);y<=head.y+d(.18f);y++) {
                int left=box(head.x-d(1.2f),y,head.x-d(.78f),y);
                int right=box(head.x+d(.78f),y,head.x+d(1.2f),y);
                if(left>=.24f*g&&right>=.24f*g)through=true;
            }
            return -2*bands-(through?2:1);
        }
        int rails(int x,int lo,int hi) {
            int start=-1, last=-100, best=0;
            for(int y=Math.max(0,lo);y<=Math.min(h-1,hi)+1;y++) {
                if(y<=hi&&dark(x,y,145)){if(start<0)start=y;continue;}
                if(start<0)continue;
                int length=y-start,center=(y+start)/2;start=-1;
                if(length<.18f*g||length>.96f*g)continue;
                if(center-last>=.32f*g&&center-last<=1.45f*g)return 2;
                last=center;best=1;
            }
            return best;
        }
        int bridge(Head a,Head b) {
            if(b.shaft-a.shaft<.90f*g||b.shaft-a.shaft>4.1f*g)return 0;
            int lo=Math.round(Math.min(a.y,b.y)-5.6f*g),hi=Math.round(Math.min(a.y,b.y)-.42f*g);
            int one=0,two=0;boolean ends=true;
            for(int i=1;i<=5;i++) {
                int n=rails(a.shaft+(b.shaft-a.shaft)*i/6,lo,hi);
                if(n>0)one++;
                if(n==2)two++;if((i==1||i==5)&&n!=2)ends=false;
            }
            return two>=4&&ends?2:one>=4?1:0;
        }
        boolean hook(Head head,int side) {
            int count=0;
            for(float p:new float[]{.35f,.5f,.65f}) {
                int n=rails(head.shaft+side*d(p),head.y-d(5.5f),head.y-d(.5f));
                if(n==2)count++;
            }
            return count>=2;
        }
        boolean dotted(Head head) {
            int r=d(.12f),area=(2*r+1)*(2*r+1);
            for(int x=head.x+d(.75f);x<=head.x+d(1.55f);x++)for(int y=head.y-d(.75f);y<=head.y;y++)
                if(box(x-r,y-r,x+r,y+r)>=.52f*area
                        &&box(x-d(.23f),y-d(.4f),x+d(.23f),y-d(.24f))<=.28f*g
                        &&box(x-d(.41f),y-d(.18f),x-d(.29f),y+d(.18f))<=.12f*g
                        &&box(x+d(.29f),y-d(.18f),x+d(.46f),y+d(.18f))<=.12f*g)return true;
            return false;
        }
        int rest(int left,int right) {
            // A terminal cursive quarter rest has two separate curved lobes
            // across adjacent spaces, with no pitched shaft through the row.
            int topY=Math.round(top+1.5f*g),bottomY=Math.round(top+3.95f*g);
            for(int x=left;x+d(1.5f)<right;x++) {
                int a=0,b=0,span=0;
                for(int y=topY;y<=bottomY;y++) {
                    float pos=(y-top)/g;
                    if(Math.abs(pos-Math.round(pos))<.18f)continue;
                    int l=box(x,y,x+d(.7f),y),r=box(x+d(.75f),y,x+d(1.5f),y);
                    if(l>=.16f*g)a++;
                    if(r>=.16f*g)b++;
                    if(l+r>=.35f*g)span++;
                }
                if(a>=.50f*g&&b>=.50f*g&&span>=.52f*g)return x+d(.75f);
            }
            return -1;
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] gray,byte[] raw,
            int w,int h,int page) {
        if(page!=0||gray==null||raw==null||gray==raw||gray.length!=(long)w*h||raw.length!=gray.length
                ||w<6L*h||w>4608||h<96||h>480||score.measures().size()<5||score.measures().size()>16
                ||score.meterChanges().size()!=1||score.meterChanges().get(0).numerator()!=2
                ||score.meterChanges().get(0).denominator()!=4||score.notes().size()<12||score.notes().size()>150
                ||score.keyChanges().size()!=1||score.keyChanges().get(0).fifths()!=-3
                ||!score.rests().isEmpty()||score.openingPickup()||!score.multiRestGroups().isEmpty()
                ||score.notes().stream().anyMatch(n->n.staffCount()!=1||n.tiedFromPrevious()||n.tupletDivisor()!=1
                || (n.boundaryTies()!=0 && (n.measureIndex()!=score.measures().size()-1 || n.boundaryTies()!=4))
                ||n.crossStaffBeam()||n.kind()!=ScoreNoteEvent.Kind.PITCHED
                ||n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY))return score;
        var frame=IsolatedStaffFrame.find(new byte[raw.length],raw,w,h);
        if(frame==null||frame.enclosed(w)||Math.abs(frame.slope())<.008f
                ||!IsolatedStaffFrame.confirmsRow(score.measures(),raw,w,h))return score;
        int left=Math.round(score.measures().get(0).left()*w);
        float local=frame.top()+frame.slope()*(left-w*.5f);
        int end=ScriptHeader.compactTrebleEnd(raw,w,h,left,local,frame.gap());
        if(end<0||Math.abs(end-ScriptHeader.compactTrebleEnd(gray,w,h,left,local,frame.gap()))>frame.gap()*.5f)return score;
        var a=new Ink(raw,w,h,frame);
        var b=new Ink(gray,w,h,frame);
        var rows=new ArrayList<Row>();
        for(int m=0;m<score.measures().size();m++){
            var bar=score.measures().get(m);
            int start=Math.round(bar.left()*w),right=Math.round(bar.right()*w);
            if(m==0)start=Math.max(start,end);
            var ha=a.heads(start,right);var hb=b.heads(start,right);
            var heads=new ArrayList<Head>();
            for(var x:hb)if(ha.stream().anyMatch(y->Math.abs(x.x-y.x)<.5f*a.g&&Math.abs(x.y-y.y)<.55f*a.g))heads.add(x);
            // A compact high mark over the first shaft can be a handwritten dynamic.
            if(m==0&&heads.size()>2&&heads.get(1).x-heads.get(0).x<1.2f*a.g
                    &&heads.get(1).y-heads.get(0).y>2*a.g&&b.bridge(heads.get(0),heads.get(1))==0)heads.remove(0);
            if(heads.size()<2||heads.size()>10)return score;
            var links=new ArrayList<Integer>();
            for(int i=1;i<heads.size();i++){
                int r1=a.bridge(heads.get(i-1),heads.get(i)),r2=b.bridge(heads.get(i-1),heads.get(i));
                if((r1==0)!=(r2==0))return score;
                links.add(Math.min(r1,r2));
            }
            var marks=new ArrayList<Mark>();
            int ticks=0;
            for(int i=0;i<heads.size();i++){
                var head=heads.get(i);int p=i==0?0:links.get(i-1),n=i==links.size()?0:links.get(i);
                int level=Math.max(p,n);if(level==0)return score;
                boolean dot=a.dotted(head)&&b.dotted(head);
                if(level==1&&!dot&&((p==1&&a.hook(head,-1)&&b.hook(head,-1))
                        ||(n==1&&a.hook(head,1)&&b.hook(head,1))))level=2;
                int step=a.step(head);if(step!=b.step(head)||step < -7||step>10||dot&&level!=1)return score;
                ticks += dot ? 3 : level == 2 ? 1 : 2;
                marks.add(new Mark(head,step,level,dot));
            }
            int rest=-1;
            if(ticks==4){
                int from=heads.get(heads.size()-1).x+a.d(1.2f);
                int ra=a.rest(from,right-a.d(.25f)),rb=b.rest(from,right-b.d(.25f));
                if(ra<0||rb<0||Math.abs(ra-rb)>.65f*a.g)return score;
                rest=(ra+rb)/2;
            }else if(ticks!=8)return score;
            rows.add(new Row(marks,links,rest));
        }
        if (score.notes().stream().anyMatch(n -> n.boundaryTies() != 0)
                && rows.get(rows.size()-1).restX() < 0) return score;
        return rebuild(score,rows,frame,w,h,page);
    }

    private static ScorePageInterpretation rebuild(ScorePageInterpretation score,List<Row> rows,
            IsolatedStaffFrame.Frame frame,int w,int h,int page) {
        var notes=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        var rests=new ArrayList<ScoreRestEvent>();
        var groups=new ArrayList<ScoreBeamSource.Group>();
        var context=score.clockContextSource();
        if(context.noteCount()!=score.notes().size())return score;
        var used=new java.util.BitSet();
        int begin=score.beamSource().noteOrigins().stream().flatMap(java.util.Optional::stream)
                .mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1)+1;
        for(int m=0;m<rows.size();m++){
            var row=rows.get(m);var bar=score.measures().get(m);
            float left=bar.left()*w,span=(bar.right()-bar.left())*w;
            int at=notes.size();
            for(var mark:row.notes){
                var head=mark.head;
                float y=head.y+Math.round(frame.slope()*(head.x-w*.5f));
                int owner=-1;float best=Float.MAX_VALUE;
                for(int i=0;i<score.notes().size();i++){
                    var p=score.notes().get(i);if(p.measureIndex()!=m||used.get(i))continue;
                    float dx=Math.abs(left+p.positionInMeasure()*span-head.x),dy=Math.abs(p.pageY()*h-y);
                    if(dx<frame.gap()*.68f&&dy<frame.gap()*.75f&&dx+dy<best){best=dx+dy;owner=i;}
                }
                if(owner>=0)used.set(owner);
                int clef=owner>=0?score.notes().get(owner).clefBottomDiatonic():score.notes().get(0).clefBottomDiatonic();
                var n=new ScoreNoteEvent(m,(head.x-left)/span,mark.step,0,1,y/h,false,mark.dotted?1:0,
                        mark.levels,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withClef(clef).withStemDirection(1);
                if(owner>=0)n=n.withArticulations(score.notes().get(owner).articulations());
                notes.add(n);owners.add(owner);
            }
            if(row.restX>=0){
                float y=frame.top()+2.5f*frame.gap()+frame.slope()*(row.restX-w*.5f);
                rests.add(new ScoreRestEvent(m,(row.restX-left)/span,y/h,1.5f*frame.gap()/h,0,1,1));
            }
            int start=0;
            for(int i=0;i<=row.bridges.size();i++)if(i==row.bridges.size()||row.bridges.get(i)==0){
                var cols=new ArrayList<ScoreBeamSource.Column>();var bridges=new ArrayList<Integer>();var hooks=new ArrayList<ScoreBeamSource.Hook>();
                for(int j=start;j<=i;j++){
                    cols.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(page,begin+at+j))));
                    if(j<i)bridges.add((1<<row.bridges.get(j))-1);
                    int previous=j>start?row.bridges.get(j-1):0,next=j<i?row.bridges.get(j):0;
                    if(row.notes.get(j).levels==2&&Math.max(previous,next)==1)
                        hooks.add(new ScoreBeamSource.Hook(j-start,2,j>start?ScoreBeamSource.Direction.BACKWARD:ScoreBeamSource.Direction.FORWARD));
                }
                if(cols.size()<2)return score;
                groups.add(new ScoreBeamSource.Group("sloped-rail-"+page+"-"+m+"-"+start,cols,bridges,hooks));start=i+1;
            }
        }
        if(used.cardinality()<score.notes().size()*.6f||used.cardinality()<notes.size()*.6f)return score;
        // A head rejected by the two optical inventories must sit over an independently
        // read shaft (a beam/ledger alias), or in the verified terminal rest region.
        for(int i=0;i<score.notes().size();i++)if(!used.get(i)){
            var n=score.notes().get(i);var bar=score.measures().get(n.measureIndex());var row=rows.get(n.measureIndex());
            float x=w*(bar.left()+n.positionInMeasure()*(bar.right()-bar.left()));
            float y=n.pageY()*h-frame.slope()*(x-w*.5f);
            boolean alias=row.notes.stream().anyMatch(k->Math.abs(k.head.x-x)<1.05f*frame.gap()&&k.head.y-y>.55f*frame.gap());
            if(!alias&&(row.restX<0||Math.abs(row.restX-x)>1.45f*frame.gap()))return score;
        }
        var edited=score.withNotes(notes,owners);
        var origins=new ArrayList<java.util.Optional<ScoreBeamSource.Anchor>>();
        for(int i=0;i<notes.size();i++)origins.add(java.util.Optional.of(new ScoreBeamSource.Anchor(page,begin+i)));
        var changed = new java.util.HashSet<Integer>();
        for (int i = 0; i < notes.size(); i++) changed.add(i);
        return edited.withRests(rests).withBeamSource(new ScoreBeamSource(groups,List.of(),origins))
                .withClockContextSource(context.afterNoteInsertions(owners).withoutNoteObservations(changed).withRestCount(rests.size()));
    }

    static void place(ScorePageInterpretation score,java.util.Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out){
        if(score.beamSource().groups().stream().noneMatch(g->g.id().startsWith("sloped-rail-")))return;
        var owned=new java.util.BitSet();
        for(var g:score.beamSource().resolve().groups())if(g.source().id().startsWith("sloped-rail-"))
            for(var c:g.columns())if(c.usable()&&c.owners().size()==1)owned.set(c.owners().get(0));
        for(int i=0,end;i<score.notes().size();i=end){
            int m=score.notes().get(i).measureIndex();end=i+1;
            while(end<score.notes().size()&&score.notes().get(end).measureIndex()==m)end++;
            if(owned.nextClearBit(i)<end)continue;
            double time=0;var pending=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
            for(int j=i;j<end;j++){
                var n=score.notes().get(j);
                if(n.beamCount()<1||n.beamCount()>2||n.tiedFromPrevious()||n.tupletDivisor()!=1)break;
                double duration=n.beamCount()==2?.25:n.augmentationDots()==1?.75:.5;
                pending.put(n,new GrandStaffPulseClock.Placement(time,duration,2));time+=duration;
            }
            double rest=score.rests().stream().filter(r->r.measureIndex()==m).mapToDouble(ScoreRestEvent::durationBeats).sum();
            if(time+rest==2&&pending.size()==end-i)out.putAll(pending);
        }
    }
}
