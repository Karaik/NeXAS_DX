package com.giga.nexas.transfer.bhe2bsdx.meka.sou.actions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventNokezori;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;
import com.giga.nexas.service.BsdxBinService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SouFeiProjectilesTest {
    @TempDir Path temp;
    private static final String ENCODING = "windows-31j";
    private final BsdxBinService service = new BsdxBinService();

    private Waz read(Path path) throws Exception {
        return (Waz) service.parse(path.toString(), ENCODING).getData();
    }

    private static List<SkillInfoObject> events(Waz wz, int id, int phase, int slot) {
        return wz.getSkillList().get(id).getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(row -> row.getUnitQuantity() == slot).findFirst().orElseThrow().getSkillInfoObjectList();
    }

    private static List<Integer> launches(Waz wz, int id, int phase) {
        return events(wz, id, phase, 48).stream().map(CEventEffect.class::cast)
                .flatMap(e -> e.getCeventEffectUnitList().stream())
                .filter(q -> q.getUnitSlotNum() == 3 && q.getBuffer() == 1)
                .map(q -> (CEventWazaSelect) q.getData()).filter(e -> e.getWazFileNo() == 6)
                .map(CEventWazaSelect::getWazSequenceNo).toList();
    }

    @Test void fieldReturnsAndOnlyTheSouEdgeChangesItsObjectReferences() throws Exception {
        var path = Path.of("target/bfe-playable-builds/latest.json");
        var assets = Path.of(new ObjectMapper().readTree(path.toFile()).required("assetRoot").asText());
        var sou = read(assets.resolve("Sou.waz"));
        var source = assets.resolve("Laser.waz");
        var laser = read(source);
        int start = laser.getSkillList().size();
        assertEquals(2, events(sou, 675, 1, 71).size());
        assertEquals(List.of(380), launches(sou, 682, 1));
        SouFeiProjectiles.install(sou, laser);
        assertThrows(IllegalStateException.class, () -> SouFeiProjectiles.install(sou, laser));
        var out = temp.resolve("Laser.waz");
        var actor = temp.resolve("Sou.waz");
        service.generate(out.toString(), laser, ENCODING);
        service.generate(actor.toString(), sou, ENCODING);
        assertEquals(Files.size(source), Files.mismatch(source, out));
        var loaded = read(out);
        var main = read(actor);
        var routes = events(main, 675, 1, 71);
        assertEquals(1, routes.size());
        var rule = (CEventChange) routes.get(0);
        assertEquals(1, rule.getStartFrame());
        assertEquals(List.of(0, 0), rule.getBsdxInfoCollectionList2().get(0).getTypeList());
        assertEquals(List.of(start), launches(main, 682, 1));
        assertEquals(List.of(381, 382), launches(loaded, 380, 0));
        assertEquals(List.of(381, start+1), launches(loaded, start, 0));
        int operands = 0;
        for (int id : List.of(start, start+1)) {
            var hit = (CEventHit) events(loaded, id, id == start ? 1 : 0, 41).get(0);
            for (var item : hit.getCeventHitUnitList()) {
                if (!(item.getData() instanceof CEventNokezori reaction)) continue;
                for (var row : reaction.getCeventNokezoriUnitList()) {
                    if (!(row.getData() instanceof CEventTerm term) || term.getTypeId() != 11) continue;
                    var operand = term.getBsdxInfoCollectionList().get(0);
                    assertFalse(operand.getIntList3().contains(8));
                    assertFalse(operand.getIntList4().contains(8));
                    operands++;
                }
            }
        }
        assertEquals(6, operands);
    }
}
