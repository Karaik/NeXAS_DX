package com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize;

import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;

import java.nio.file.Path;

public final class ProjectileHostFixture {
    private ProjectileHostFixture() { }

    public static void attach(FollowupMekaContext context, int group, String file) throws Exception {
        var path = Path.of("src/main/resources/game/bhe/waz", file + ".waz");
        var raw = (com.giga.nexas.dto.bhe.waz.Waz)new BheBinService().parse(path.toString(), "windows-31j").getData();
        var host = new BheToBsdxWazConverter().convert(raw);
        new BheInfoCollectionObjectGraphRewriter().rewrite(host, file + " projectile test");
        var groups = new WazaGroupGrp();
        while (groups.getWazaList().size() <= group) groups.getWazaList().add(new WazaGroupGrp.WazaGroupEntry());
        groups.getWazaList().get(group).setWazaDisplayName(file);
        var baseline = new TsukuyomiBsdxBaselineBundle();
        baseline.setWazaGroupGrp(groups);
        baseline.getWazByFileName().put(file + ".waz", host);
        context.setBaseline(baseline);
    }
}
