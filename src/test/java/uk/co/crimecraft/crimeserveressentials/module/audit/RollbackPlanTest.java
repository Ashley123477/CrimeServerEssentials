package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RollbackPlanTest {
    private String snap(String name) { return new BlockSnapshot("{Name:\"minecraft:"+name+"\"}","").encode(); }
    private AuditRecord row(long id,int x,String before,String after) {
        return new AuditRecord(id,id,"uuid","Alice","block","minecraft:overworld",x,64,0,"","",snap(before),snap(after),"t");
    }
    @Test void rollbackUsesLatestExpectedAndEarliestOriginalAndRestoreReversesIt() {
        var rows=List.of(row(2,0,"stone","dirt"),row(1,0,"air","stone"));
        var plan=RollbackPlan.reduce(rows,false); assertEquals(1,plan.changes().size()); assertEquals(0,plan.discontinuous());
        assertEquals(snap("dirt"),plan.changes().getFirst().expected()); assertEquals(snap("air"),plan.changes().getFirst().desired());
        var restore=RollbackPlan.reduce(List.of(row(3,0,"dirt","air")),true);
        assertEquals(snap("air"),restore.changes().getFirst().expected()); assertEquals(snap("dirt"),restore.changes().getFirst().desired());
    }
    @Test void omittedInterveningChangesCannotBeOverwritten() {
        var plan=RollbackPlan.reduce(List.of(row(3,0,"dirt","glass"),row(1,0,"air","stone"),row(2,1,"air","stone")),false);
        assertEquals(1,plan.discontinuous()); assertEquals(1,plan.changes().size()); assertEquals(1,plan.changes().getFirst().x());
    }
    @Test void nbtComparisonIgnoresKeyOrderButDetectsComponentDifferences() {
        var a=new BlockSnapshot("{Name:\"mod:machine\",Properties:{facing:\"north\"}}","{id:\"mod:machine\",energy:42L,items:[{id:\"mod:item\",count:2}]}");
        var b=new BlockSnapshot("{Properties:{facing:\"north\"},Name:\"mod:machine\"}","{energy:42L,id:\"mod:machine\",items:[{count:2,id:\"mod:item\"}]}");
        assertTrue(a.equivalent(b));
        assertFalse(a.equivalent(new BlockSnapshot(b.state(),b.blockEntity().replace("42L","43L"))));
    }
}
