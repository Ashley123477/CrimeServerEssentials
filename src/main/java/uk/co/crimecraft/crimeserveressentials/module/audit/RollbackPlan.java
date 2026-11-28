package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.util.*;

/** Pure history reduction. Discontinuous histories are excluded rather than undoing another actor's edits. */
public final class RollbackPlan {
    public record Change(String dimension,int x,int y,int z,String expected,String desired) {}
    public record Result(List<Change> changes,int discontinuous) {}
    public static Result reduce(List<AuditRecord> newestFirst,boolean restore) {
        var groups=new LinkedHashMap<String,List<AuditRecord>>();
        for(var row:newestFirst) groups.computeIfAbsent(row.dimension()+":"+row.x()+":"+row.y()+":"+row.z(),k->new ArrayList<>()).add(row);
        var changes=new ArrayList<Change>(); int skipped=0;
        for(var rows:groups.values()) {
            var newest=rows.getFirst(); var oldest=rows.getLast(); boolean continuous=true;
            for(int i=0;i+1<rows.size();i++) {
                try { if(!BlockSnapshot.decode(rows.get(i).before()).equivalent(BlockSnapshot.decode(rows.get(i+1).after()))) continuous=false; }
                catch(Exception invalid) { continuous=false; }
            }
            if(!continuous) { skipped++; continue; }
            changes.add(new Change(newest.dimension(),newest.x(),newest.y(),newest.z(),
                    restore?oldest.after():newest.after(),restore?newest.before():oldest.before()));
        }
        return new Result(List.copyOf(changes),skipped);
    }
}
