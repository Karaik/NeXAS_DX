package com.giga.nexas.transfer.bfe2bsdx.batch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek.MekMaterialBlock.PluginEntry;
import com.giga.nexas.dto.bsdx.mek.Mek.MekWeaponInfo;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Rebuild a player MEK from the SLPM-65904 move catalog against an assembled Tooru stage. */
public final class BatchMek {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final int effectGroup;
    private final int spriteCount;
    private final int voiceCount;
    private static final Path DX = Path.of("src/main/resources/game/bsdx");
    private final BsdxBinService codec = new BsdxBinService();
    private final Map<Integer, Spm> sprites = new HashMap<>();
    private final Map<Integer, Waz> shared = new HashMap<>();
    private final int self;

    private record Profile(String pilot, String roman, String description, int type, int health,
                           int melee, int shot, int armor, int mobility) {}

    private static Profile profile(String name) throws IOException {
        // CPU headers give Genha 3 bars, Yagisawa 4, Bachelor 3 or 4. Use the
        // Tooru 500-HP scale and his movement, booster and combo settings.
        return switch (name) {
            case "Genha" -> new Profile("ゲンハ", "GENHA",
                    "回転刃と鋭い爪で相手を切り刻む近距離型。地雷で退路を断ち、一気に間合いを詰める。",
                    13, 500, 5, 3, 3, 5);
            case "Yagisawa" -> new Profile("八木澤 宗次", "SOJI YAGISAWA",
                    "拳法を駆使する近距離型。素早い連撃と打ち上げ技を得意とし、離れた相手には気功で応戦する。",
                    13, 550, 5, 3, 4, 4);
            case "Bachelor" -> new Profile("バチェラ", "BACHELOR",
                    "多彩なビットで相手を包囲する遠距離型。接近してきた相手には蹴りを浴びせ、再び距離を取る。",
                    14, 500, 3, 5, 3, 5);
            case "Quwon" -> new Profile("クーウォン", "QUWON",
                    "薙刀と火槍を振るう万能型。膝蹴りから斬撃につなぎ、離れた相手は火龍砲で追撃する。",
                    15, 550, 5, 4, 4, 4);
            case "Ayane" -> new Profile("紫藤 彩音", "AYANE SHIDOU",
                    "接近戦とミサイル攻撃を得意とする。鋭い爪で斬り上げた相手に、空中で追撃を加える。",
                    13, 500, 5, 4, 3, 5);
            case "Tukina" -> new Profile("笹桐 月菜", "TSUKINA SASAGIRI",
                    "剣と盾に加え、光弾や衛星レーザーも使いこなす。掌打で浮かせ、豊富な射撃で追い詰める。",
                    15, 500, 4, 5, 3, 5);
            case "Leviathan" -> new Profile("橘 玲佳", "REIKA TACHIBANA",
                    "リバイアサンを操り、瞬間移動と広範囲の砲撃で敵を翻弄する。近距離では殻を使い、攻めに転じよう。",
                    14, 820, 4, 5, 5, 4);
            // REN01A.BIN 的 108230 自我介绍标注「みずさか れん」。
            case "Leviathan2" -> new Profile("水坂 憐", "REN MIZUSAKA",
                    "リバイアサンの力で光の糸を放ち、敵の逃げ道をふさぐ。接近した敵を「永遠の世界」に引き込もう。",
                    14, 850, 5, 5, 5, 4);
            case "Shindou" -> new Profile("やかま進藤", "YAKAMA SHINDOU",
                    "変則的な打撃で切り込み、やかマシンガンとメカ進藤で逃げる相手を追い詰める。",
                    13, 530, 5, 4, 3, 5);
            case "Kiyoka" -> new Profile("清香", "KIYOKA",
                    "衛星からの砲撃を得意とする。接近してきた相手はハリセンで迎撃しよう。",
                    14, 510, 3, 5, 4, 4);
            case "Hiyori" -> new Profile("まじかるひよりん", "MAGICAL HIYORIN",
                    "まじかるな武器を次々と持ち替えて連撃を繰り出す。小型のひよりんも攻撃に加わる。",
                    15, 500, 5, 4, 3, 5);
            case "Fau" -> new Profile("ファウ", "FOU",
                    "注射器やメスで攻撃する。そよ風の贈り物で竜巻を起こし、遠くの敵を引き寄せる。",
                    15, 540, 4, 5, 4, 4);
            default -> throw new IOException("Unknown BFE player " + name);
        };
    }

    private BatchMek(int spriteId, BfeBatch batch) {
        self = spriteId;
        effectGroup = batch == BfeBatch.NEKO ? batch.finalSpriteCount() - 1 : 155;
        spriteCount = batch.finalSpriteCount();
        voiceCount = batch.finalVoiceCount();
    }

    private <T> T read(Path file, Class<T> type) throws IOException {
        return type.cast(codec.parse(file.toString(), "windows-31j").getData());
    }

    public static Mek build(Path baseline, String name, JsonNode character, int wzId,
                            int spriteId, int voiceId) throws IOException {
        Path root = Path.of(System.getProperty("bfe.resourceRoot", "D:/BDY/NeXAS_Resources/bfe_resources"));
        return build(baseline, root, name, character, wzId, spriteId, voiceId);
    }

    static Mek build(Path baseline, Path resources, String name, JsonNode character, int wzId,
                     int spriteId, int voiceId) throws IOException {
        return build(baseline, resources, name, character, wzId, spriteId, voiceId, null);
    }

    static Mek build(Path baseline, Path resources, String name, JsonNode character, int wzId,
                     int spriteId, int voiceId, Path common) throws IOException {
        Profile p = profile(name);
        var batch = BfeBatch.forActor(name);
        int ordinal = batch.ordinalOf(name);
        if (voiceId != batch.voiceBase() + ordinal || spriteId != batch.spriteBase() + ordinal
                || wzId != batch.wazBase() + ordinal
                || !character.path("file").asText().equals(name + ".waz")) {
            throw new IOException("Unmatched trio catalog or group numbers for " + name);
        }
        Path source = resources.resolve(batch.source());
        Path effect = switch (batch) {
            case TRIO -> source.resolve("sprites/EFFECT/TrioEft.spm");
            case NEKO -> source.resolve("sprites/EFFECT/NekoEft.spm");
            default -> baseline.resolve("TrioEft.spm");
        };
        var builder = new BatchMek(spriteId, batch);
        if (batch == BfeBatch.NEKO) {
            // The PS2 equipment also emits native hit sparks, ground effects
            // and line chains. Resolve their exact 03 indices, without copying
            // or changing any of those common files in the cumulative 05.
            if (common == null) throw new IOException("Missing Tooru handoff for PS2 effects");
            builder.shared.put(0, builder.read(common.resolve("Effect.waz"), Waz.class));
            builder.sprites.put(0, builder.read(common.resolve("Tama.spm"), Spm.class));
            builder.sprites.put(4, builder.read(common.resolve("Mark.spm"), Spm.class));
            builder.sprites.put(6, builder.read(common.resolve("Link.spm"), Spm.class));
        }
        return builder.assemble(baseline, source, effect, name, p, character, wzId);
    }

    private Mek assemble(Path baseline, Path trio, Path effect, String name, Profile p,
                         JsonNode character, int wzId) throws IOException {
        Path actions = trio.resolve("actions");
        var mek = read(baseline.resolve("Tooru.mek"), Mek.class);
        var kou = read(DX.resolve("mek/Kou.mek"), Mek.class);
        var main = read(actions.resolve(name + ".waz"), Waz.class);
        sprites.put(self, read(trio.resolve("sprites").resolve(name.toUpperCase(Locale.ROOT))
                .resolve(name + ".spm"), Spm.class));
        sprites.put(effectGroup, read(effect, Spm.class));
        // A missile smoke trail in the new Tama04 tail uses the native Laser line chain.
        var link = baseline.resolve("Link.spm");
        if (!sprites.containsKey(6)) sprites.put(6, read(Files.isRegularFile(link) ? link : DX.resolve("spm/Link.spm"), Spm.class));
        shared.put(2, read(actions.resolve("Tama02.waz"), Waz.class));
        shared.put(4, read(actions.resolve("Tama04.waz"), Waz.class));
        shared.put(6, read(actions.resolve("Laser.waz"), Waz.class));

        mek.setFileName(name);
        var basic = mek.getMekBasicInfo();
        int originalSprite = basic.getSpmFileSequence();
        // 两台机体共用原盘机体名，驾驶员、动作组与选人图仍然独立。
        basic.setMekName(name.startsWith("Leviathan") ? "リバイアサン" : p.pilot());
        basic.setMekNameEnglish(name.toUpperCase(Locale.ROOT));
        basic.setPilotNameKanji(p.pilot());
        basic.setPilotNameRoma(p.roman());
        basic.setMekDescription(p.description());
        basic.setMekType(p.type());
        basic.setBaseHealth(p.health());
        // The large boss shell presents a three-times-wider target than a
        // normal pilot. Restore its stamina and protect against light pokes.
        if (name.startsWith("Leviathan")) basic.setPermanentArmor(18);
        basic.setFightingAbility(p.melee());
        basic.setShootingAbility(p.shot());
        basic.setDurability(p.armor());
        basic.setMobility(p.mobility());
        basic.setWazFileSequence(wzId);
        basic.setSpmFileSequence(self);
        // PairBlock references the same 0..10 basic skills as Tooru. The independent
        // voice installer fills the actor table and material groups after this step.
        var voice = new Mek.MekVoiceInfo();
        voice.setVersion(-1);
        mek.setMekVoiceInfo(voice);
        equipment(mek, kou, main, character);
        material(mek, main, originalSprite);
        return mek;
    }

    private static void equipment(Mek mek, Mek kou, Waz main, JsonNode catalog) throws IOException {
        var weapons = new LinkedHashMap<Integer, MekWeaponInfo>();
        var byTemplate = new HashMap<Integer, Integer>();
        for (JsonNode spec : catalog.required("weapons")) {
            int template = spec.required("template").asInt();
            int skill = spec.required("skill").asInt();
            var source = kou.getMekWeaponInfoMap().get(template);
            if (source == null || skill != 12 + weapons.size() || skill >= main.getSkillList().size()
                    || source.getWeaponCategory() != (spec.required("fc").asBoolean() ? 1 : 0)) {
                throw new IOException("Invalid equipment template " + template + " for skill " + skill);
            }
            var action = main.getSkillList().get(skill);
            if (!spec.required("name").asText().equals(action.getSkillNameJapanese())
                    || !spec.required("code").asText().equals(action.getSkillNameEnglish())) {
                throw new IOException("WAZ and equipment catalog disagree at " + skill);
            }
            // Some template IDs repeat (bits, blades). Give each weapon its own mutable row.
            MekWeaponInfo row = JSON.convertValue(source, MekWeaponInfo.class);
            row.setWeaponName(action.getSkillNameJapanese());
            row.setWeaponSequence(action.getSkillNameEnglish());
            row.setWeaponDescription(spec.required("description").asText());
            row.setWazSequence(skill);
            row.setHeatMaxConsumption(spec.required("heat").asInt());
            row.setHeatMinConsumption(spec.required("heatMin").asInt());
            // The original preview ranges belong to Kou's different animation
            // and movement. Keep projectile trials at their tested range and
            // show the short kicks and slashes at contact distance.
            switch (action.getSkillNameJapanese()) {
                case "斬手", "禍刃", "凶刃", "翻身裏蹴り", "徹し", "居合連脚", "断空脚",
                     "ドロップキック", "オーバーヘッドキック", "ミサイルキック", "フットスタンプ",
                     "ビット：吸着マイン", "リングビット：吸着マイン"
                        -> row.setStartPointWhenDemonstrate(48);
                case "爆裂扇", "コスモスフィールド", "ワイヤーマイン" -> row.setStartPointWhenDemonstrate(100);
            }
            row.setWeaponIdentifier(0);
            row.setUpgradeExp(0);
            byTemplate.putIfAbsent(template, weapons.size());
            weapons.put(weapons.size(), row);
        }
        var initial = mek.getMekWeaponInfoMap().values().stream()
                .filter(w -> w.getWeaponCategory() == 2).findFirst().orElseThrow();
        int last = catalog.required("initializer").asInt();
        if (last != weapons.size() + 12 || last + 1 != main.getSkillList().size()
                || !initial.getWeaponName().equals(main.getSkillList().get(last).getSkillNameJapanese())) {
            throw new IOException("Invalid initializer in " + main.getFileName());
        }
        initial.setWazSequence(last);
        weapons.put(weapons.size(), initial);
        mek.setMekWeaponInfoMap(weapons);
        // The AI tables originate in Kou. An exact template match wins; otherwise
        // rotate through moves of the same AI role, never through an equipment slot.
        Map<Integer, List<Integer>> slots = new HashMap<>();
        weapons.forEach((id, w) -> slots.computeIfAbsent(role(w), k -> new ArrayList<>()).add(id));
        var next = new HashMap<Integer, Integer>();
        for (var table : kou.getMekAiInfoList()) {
            for (var event : table.getCpuEventList()) {
                if (!(event instanceof CCpuEventAttack attack)) continue;
                int old = attack.getMekWeaponInfoMapNo();
                Integer index = byTemplate.get(old);
                if (index == null) {
                    int role = role(kou.getMekWeaponInfoMap().get(old));
                    var pool = slots.get(role);
                    if (pool == null || pool.isEmpty()) throw new IOException("No AI role " + role);
                    index = pool.get((next.merge(role, 1, Integer::sum) - 1) % pool.size());
                }
                attack.setMekWeaponInfoMapNo(index);
            }
        }
        mek.setMekAiInfoList(kou.getMekAiInfoList());
    }

    private static int role(MekWeaponInfo weapon) {
        return weapon.getWeaponCategory() > 0 ? weapon.getWeaponCategory() + 1
                : weapon.getWeaponType() == 0 ? 0 : 1;
    }

    private static void pad(List<int[]> groups, int count) throws IOException {
        if (groups.size() > count) throw new IOException("Unexpected material group width " + groups.size());
        while (groups.size() < count) groups.add(new int[0]);
    }

    private void material(Mek mek, Waz main, int originalSprite) throws IOException {
        var block = mek.getMekMaterialBlock();
        var regular = new ArrayList<>(block.getRegularEntries());
        if (regular.size() != block.getRegularCount() || regular.size() != 7 + block.getExtraRegularCount()) {
            throw new IOException("Broken Tooru material header");
        }
        int seCount = regular.get(0).getSeGroups().size();
        var basic = new TreeSet<Integer>();
        for (int anim = 0; anim < 48; anim++) images(self, anim, basic);
        for (var row : regular) {
            row.setOffset(0);
            row.setLength(0);
            var groups = row.getSpriteGroups();
            pad(groups, spriteCount);
            if (groups.get(originalSprite).length != 0) groups.set(self, values(basic));
            groups.set(originalSprite, new int[0]);
            row.getVoiceGroups().clear();
            pad(row.getVoiceGroups(), voiceCount);
        }
        List<PluginEntry> trailing = new ArrayList<>();
        for (var weapon : mek.getMekWeaponInfoMap().values()) {
            var row = new PluginEntry();
            row.setLength(0);
            row.setOffset(0);
            pad(row.getSpriteGroups(), spriteCount);
            pad(row.getSeGroups(), seCount);
            pad(row.getVoiceGroups(), voiceCount);
            var closure = new Materials();
            closure.visit(JSON.valueToTree(main.getSkillList().get(weapon.getWazSequence())));
            closure.sprite.forEach((group, ids) -> row.getSpriteGroups().set(group, values(ids)));
            closure.se.forEach((group, ids) -> row.getSeGroups().set(group, values(ids)));
            trailing.add(row);
        }
        var entries = new ArrayList<>(regular);
        entries.addAll(trailing);
        block.setEntries(entries);
        block.setRegularEntries(regular);
        block.setTrailingEntries(trailing);
    }

    private static int[] values(Set<Integer> group) {
        return group.stream().mapToInt(Integer::intValue).toArray();
    }

    private void images(int group, int anim, Set<Integer> ids) throws IOException {
        var spm = sprites.get(group);
        if (spm == null || anim < 0 || anim >= spm.getAnimData().size()) {
            throw new IOException("Unknown sprite reference " + group + "/" + anim);
        }
        for (var pattern : spm.getAnimData().get(anim).getPatData()) {
            for (int base : pattern.getPageNo()) {
                for (int direction = 0; direction < (group == self ? 8 : 1); direction++) {
                    var page = spm.getPageData().get(base + direction);
                    for (var chip : page.getChipData()) ids.add(chip.getImageNo());
                }
            }
        }
    }

    private record Target(int group, int skill) {}

    /** One closure per weapon, including nested hit effects and projectile SE. */
    private final class Materials {
        private final Set<Target> seen = new HashSet<>();
        private final Map<Integer, Set<Integer>> sprite = new HashMap<>();
        private final Map<Integer, Set<Integer>> se = new HashMap<>();

        void visit(JsonNode node) throws IOException {
            if (!node.isContainerNode()) return;
            if (node.hasNonNull("actionGroupNumber")) {
                int slot = node.required("spmFileSequence").asInt();
                int group = slot == -1 ? self : slot;
                images(group, node.get("actionGroupNumber").asInt(),
                        sprite.computeIfAbsent(group, k -> new TreeSet<>()));
            }
            if (node.path("typeId").asInt() == 23 && node.hasNonNull("byteDataList")) {
                for (var bytes : node.get("byteDataList")) {
                    var data = ByteBuffer.wrap(bytes.binaryValue()).order(ByteOrder.LITTLE_ENDIAN);
                    se.computeIfAbsent(data.getInt(), k -> new TreeSet<>()).add(data.getInt());
                }
            }
            if (node.hasNonNull("wazFileNo") && node.hasNonNull("wazSequenceNo")) {
                var ref = new Target(node.get("wazFileNo").asInt(), node.get("wazSequenceNo").asInt());
                if (!seen.add(ref)) return;
                Waz file = shared.get(ref.group());
                if (file == null || ref.skill() < 0 || ref.skill() >= file.getSkillList().size()) {
                    throw new IOException("Unresolved common move " + ref);
                }
                visit(JSON.valueToTree(file.getSkillList().get(ref.skill())));
            }
            for (var child : node) visit(child);
        }
    }
}
