package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSe;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectilePrepareStep;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.BheCommonProjectileResources;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.mek.BheToBsdxMekConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.graft.resolve.BheResourceIndexResolver;
import com.giga.nexas.transfer.bhe2bsdx.model.followup.FollowupGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiConvertedBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGrpAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiPackageBundle;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiRawSourceBundle;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 蒼的武装协议测试共用一条真实转换路径。只装配 WAZ、MEK 与引用，省略媒体投放。
 * 跳过本次被测武装的全部步骤，让它首次通过正式入口安装，其余动作先构成稳定前缀。
 */
public record SouProtocolFixture(FollowupMekaContext context, SouProtocolSources sources) {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public enum Subject {
        HUMAN_CANNON(SouRepair.HUMAN_CANNON),
        CURSED_BLADE(SouRepair.CURSED_BLADE, SouRepair.SECOND_BLADE_TARGET),
        SNOW_MOON(SouRepair.SNOW_MOON, SouRepair.SNOW_MOON_CAPTURE),
        FLARE_SEEKER(SouRepair.FLARE_SEEKER),
        COOL_GAIN(SouRepair.COOL_GAIN),
        BOOST_PROCTER(SouRepair.BOOST_PROCTER),
        NIGHTMARE_PARTY(SouRepair.NIGHTMARE_PARTY);

        private final Set<SouRepair> deferred;

        Subject(SouRepair... deferred) {
            this.deferred = Set.of(deferred);
        }
    }

    public static SouProtocolFixture before(Subject subject) throws Exception {
        return prepare(SouProtocolSources.load(), subject, main -> {});
    }

    public static SouProtocolFixture prepare(SouProtocolSources sources, Subject subject,
                                             Consumer<Waz> beforeRegistration) throws Exception {
        var raw = sources.raw();
        TsukuyomiBsdxBaselineBundle baseline = SouProtocolSources.loadBaseline();
        TsukuyomiConvertedBundle prepared = new TsukuyomiConvertedBundle();
        new BheCommonProjectilePrepareStep().prepare(new TsukuyomiGraftRequest(), raw, baseline, prepared);
        var plan = prepared.getCommonProjectileAppendPlan();

        Mek mek = new BheToBsdxMekConverter().convert(raw.getTsukuyomiMek());
        Waz main = new BheToBsdxWazConverter().convert(raw.getWazByFileName().get("sou.waz"));
        TsukuyomiPackageBundle selected = new TsukuyomiPackageBundle();
        selected.setTsukuyomiMek(mek);
        selected.getWazByFileName().put("sou.waz", JSON.readValue(JSON.writeValueAsBytes(main), Waz.class));

        int mainGroup = baseline.getWazaGroupGrp().getWazaList().size();
        TsukuyomiGrpAppendPlan privatePlan = privatePlan(raw, mainGroup);
        rebindWazaSelects(main, new BheResourceIndexResolver(plan, privatePlan),
                Collections.newSetFromMap(new IdentityHashMap<>()));
        new BheInfoCollectionObjectGraphRewriter().rewrite(main, "Sou " + subject + " main");
        mek.getMekBasicInfo().setWazFileSequence(mainGroup);
        beforeRegistration.accept(main);
        registerMain(baseline, main, privatePlan);

        FollowupGraftRequest request = new FollowupGraftRequest();
        request.setMekaCodeName("SOU");
        request.setWazCodeName("SOU");
        request.setWazFileName("sou.waz");
        request.setMekFileName("Sou.mek");
        request.setSpriteFileName("sou.spm");

        // 蒼使用前一个角色已准备的公共宿主，本批次的公共输出必须保持为空。
        TsukuyomiConvertedBundle current = new TsukuyomiConvertedBundle();
        current.setRawSourceBundle(raw);
        current.setCommonProjectileAppendPlan(plan);
        current.setPreparedBaselineBundle(baseline);
        current.setSelectedResourceBundle(selected);
        FollowupMekaContext context = new FollowupMekaContext();
        context.setRequest(request);
        context.setBaseline(baseline);
        context.setConvertedBundle(current);
        context.setSelectedPackage(selected);
        context.setGrpAppendPlan(privatePlan);
        context.setReboundMek(mek);
        context.setReboundWaz(main);
        for (SouRepair repair : SouRepair.values()) {
            if (!subject.deferred.contains(repair)) repair.apply(context);
        }
        return new SouProtocolFixture(context, sources);
    }

    private static TsukuyomiGrpAppendPlan privatePlan(TsukuyomiRawSourceBundle raw, int mainGroup) {
        TsukuyomiGrpAppendPlan plan = new TsukuyomiGrpAppendPlan();
        plan.setWazaGroupIndex(mainGroup);
        plan.getSourceWazGroupIndexToTargetIndex().put(raw.getTsukuyomiMek().getMekBasicInfo().getWazFileSequence(), mainGroup);
        // 验证 Flare 的私有 SE 经非恒等映射后仍正确。这里没有投放音频。
        plan.getSourceSeGroupIndexToTargetIndex().put(16, 46);
        plan.getSourceSeItemIndexToTargetIndexByGroup().put(16, new LinkedHashMap<>(Map.of(4, 11)));
        return plan;
    }

    private static void registerMain(TsukuyomiBsdxBaselineBundle baseline, Waz main, TsukuyomiGrpAppendPlan plan) {
        var entry = new WazaGroupGrp.WazaGroupEntry();
        entry.setExistFlag(1);
        entry.setWazaName("sou");
        entry.setWazaCodeName("SOU");
        entry.setWazaDisplayName("蒼");
        entry.setParam(main.getSkillList().size());
        baseline.getWazaGroupGrp().getWazaList().add(entry);
        baseline.getWazByFileName().put("sou.waz", main);
        plan.getTargetWazSkillCountByGroupIndex().put(plan.getWazaGroupIndex(), main.getSkillList().size());
    }

    public TsukuyomiRawSourceBundle raw() {
        return sources.raw();
    }

    public Map<Path, byte[]> sourceFiles() {
        return sources.sourceFiles();
    }

    public BheCommonProjectileAppendPlan plan() {
        return context.getConvertedBundle().getCommonProjectileAppendPlan();
    }

    public int mainGroup() {
        return context.getGrpAppendPlan().getWazaGroupIndex();
    }

    public Waz main() {
        return context.getReboundWaz();
    }

    private static int tamaGroup() {
        return BheCommonProjectileResources.commonProjectileWazFiles().indexOf("tama05.waz");
    }

    public String hostName() {
        return plan().getSourceWazIndexToTargetFileName().get(tamaGroup());
    }

    public int hostGroup() {
        return plan().getSourceWazIndexToTargetIndex().get(tamaGroup());
    }

    public Waz host() {
        String name = hostName();
        return context.getBaseline().getWazByFileName().entrySet().stream()
                .filter(entry -> name.equalsIgnoreCase(entry.getKey()))
                .findFirst().orElseThrow().getValue();
    }

    private static void rebindWazaSelects(Object node, BheResourceIndexResolver resolver, Set<Object> seen) throws Exception {
        if (node == null || node instanceof Number || node instanceof String || node instanceof Boolean || !seen.add(node)) {
            return;
        }
        if (node instanceof CEventSe se && se.getByteDataList() != null) {
            List<byte[]> rebound = null;
            for (int i = 0; i < se.getByteDataList().size(); i++) {
                byte[] source = se.getByteDataList().get(i);
                if (source == null || source.length < 8) continue;
                var pair = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN);
                if (pair.getInt(0) != 16 || pair.getInt(4) != 4) continue;
                var target = resolver.resolveSe(16, 4);
                byte[] independent = source.clone();
                var bytes = ByteBuffer.wrap(independent).order(ByteOrder.LITTLE_ENDIAN);
                bytes.putInt(0, target.targetGroupIndex());
                bytes.putInt(4, target.targetItemIndex());
                if (rebound == null) rebound = new ArrayList<>(se.getByteDataList());
                rebound.set(i, independent);
            }
            if (rebound != null) se.setByteDataList(rebound);
            return;
        }
        if (node instanceof CEventWazaSelect ref && ref.getWazFileNo() != null && ref.getWazFileNo() >= 0) {
            int group = ref.getWazFileNo();
            ref.setWazSequenceNo(resolver.resolveWazSkillIndex(group, ref.getWazSequenceNo()));
            ref.setWazFileNo(resolver.resolveWazGroupIndex(group));
            return;
        }
        if (node instanceof Collection<?> values) {
            for (Object value : values) rebindWazaSelects(value, resolver, seen);
            return;
        }
        if (node instanceof Map<?, ?> values) {
            for (Object value : values.values()) rebindWazaSelects(value, resolver, seen);
            return;
        }
        if (!node.getClass().getName().startsWith("com.giga.nexas.dto.")) return;
        for (Class<?> type = node.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                field.setAccessible(true);
                rebindWazaSelects(field.get(node), resolver, seen);
            }
        }
    }
}
