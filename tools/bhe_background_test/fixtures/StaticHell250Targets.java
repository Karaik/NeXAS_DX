import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.generator.BinGenerator;
import com.giga.nexas.dto.bsdx.bin.pseudo.recognizer.BsdxBinRecognizer;
import com.giga.nexas.dto.bsdx.bin.pseudo.renderer.BsdxBinRenderer;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventMove;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacDeliveryVerifier;
import com.giga.nexas.util.PacUtil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.List;

/**
 * Build a test-only Update7.pac from the original Hell250 BIN, the active Rain MEK directory and a new output
 * directory under target. Compile with the project's test classpath and run with those three arguments.
 * The deployed actor identities, health, weapons and reactions come from the supplied production resources.
 */
public final class StaticHell250Targets {
    private static final String CS = "windows-31j";
    private static final String STAGE = "Hell250：レイン種別.bin";
    private static final int TIME_LIMIT = 1800;
    private static final int[] X = {1100, 1030, 1190};
    private static final BsdxBinService CODEC = new BsdxBinService();
    private static final BsdxBinRenderer RENDERER = new BsdxBinRenderer();

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected Hell250 BIN, active MEK directory, new output directory");
        Path input = Path.of(args[0]).toRealPath();
        Path meks = Path.of(args[1]).toRealPath();
        Path requested = Path.of(args[2]).toAbsolutePath().normalize();
        Path parent = requested.getParent().toRealPath();
        if (!parent.startsWith(Path.of("target").toRealPath()) || !STAGE.equals(input.getFileName().toString()))
            throw new IllegalArgumentException("Expected Hell250 input and a new directory under target");
        Path out = Files.createDirectory(parent.resolve(requested.getFileName()));
        Path flat = Files.createDirectory(out.resolve("flat"));
        buildStage(input, flat, out);
        Mek rainPast = (Mek)CODEC.parse(meks.resolve("Rain_Past.mek").toString(), CS).getData();
        CCpuEventMove idle = rainPast.getMekAiInfoList().get(0).getCpuEventList().stream()
                .filter(CCpuEventMove.class::isInstance).map(CCpuEventMove.class::cast)
                .filter(e -> e.getMoveType() == 0 && e.getMoveSpeed() == 0 && e.getJumpType() == 0)
                .findFirst().orElseThrow();
        for (String file : List.of("Rain_Past.mek", "Rain.mek")) buildIdleEnemy(meks.resolve(file), flat, out, idle);
        PacUtil.pack(flat.toString(), "4", out);
        Path archive = out.resolve("flat.pacNew");
        PacDeliveryVerifier.verify(flat, archive);
        Files.copy(archive, out.resolve("Update7.pac"));
    }

    private static void buildStage(Path source, Path flat, Path out) throws Exception {
        Bin original = readBin(source);
        String pseudo = RENDERER.renderPseudo(original);
        var compiler = new BsdxBinRecognizer();
        Path control = out.resolve("original.bin");
        writeBin(control, compiler.compile(original, pseudo));
        sameBytes(source, control);
        Bin edited = compiler.compile(original, pseudo);
        Set<Integer> changes = new HashSet<>();
        List<String> rows = pseudo.lines().toList();
        String player = only(rows, "syscall InitDeployMek(0,");
        String left = only(rows, "syscall InitDeployMek(1,");
        String right = only(rows, "syscall InitDeployMek(2,");
        replaceLiteral(edited, player, 5, 400, 0, changes);
        replaceLiteral(edited, left, 4, 50, X[0] - X[1], changes);
        replaceLiteral(edited, right, 4, 50, X[2] - X[0], changes);
        // Keep the original argument bytecode inside the deployed entry. The existing six-argument loss slot
        // becomes Hell451's time-limit loss. The one-argument colour-reset call initializes its countdown.
        String loss = only(rows, "syscall SetCondition(50, 0, 5,");
        replaceLiteral(edited, loss, 0, 50, 51, changes);
        replaceLiteral(edited, loss, 1, 0, 8, changes);
        replaceLiteral(edited, loss, 2, 5, 1, changes);
        replaceLiteral(edited, loss, 5, 50, 0, changes);
        String timer = only(rows, "syscall SetRenderColorFilter(0)");
        replaceLiteral(edited, timer, 0, 0, TIME_LIMIT, changes);
        int call = indices(timer).get(indices(timer).size() - 1);
        Bin.Instruction op = edited.getInstructions().get(call);
        if (op.getOpcodeNum() != 7 || op.getOperandNum() != ((1 << 16) | 508))
            throw new IllegalStateException("Expected the original one-argument colour reset");
        op.setOperandNum((1 << 16) | 471);
        op.setNativeId(471);
        op.setNativeFunction("StartCountdown");
        changes.add(call);
        Path built = flat.resolve(STAGE);
        writeBin(built, edited);
        Bin checked = readBin(built);
        if (checked.getInstructions().size() != original.getInstructions().size())
            throw new IllegalStateException("The instruction count changed");
        List<String> actual = RENDERER.renderPseudo(checked).lines().map(s -> s.split(" // IRHASH=", 2)[0].strip()).toList();
        int deployEntry = actual.indexOf("entry 1002");
        List<String> reachable = actual.subList(deployEntry, deployEntry + actual.subList(deployEntry, actual.size()).indexOf("syscall Return()"));
        int clock = reachable.indexOf("syscall StartCountdown(" + TIME_LIMIT + ")");
        int condition = reachable.indexOf("syscall SetCondition(51, 8, 1, 0, (999 * -1), 0)");
        int combat = reachable.indexOf("syscall ShowOpenCombat()");
        if (deployEntry < 0 || condition < 0 || clock <= condition || combat <= clock
                || reachable.stream().filter(l -> l.startsWith("syscall InitDeployMek(")).count() != 3)
            throw new IllegalStateException("Timer and stage deployments must be reachable before combat");
        Path roundtrip = out.resolve("generated.bin");
        writeBin(roundtrip, compiler.compile(checked, RENDERER.renderPseudo(checked)));
        sameBytes(built, roundtrip);
        for (int i : changes) checked.getInstructions().set(i, original.getInstructions().get(i));
        Path recovered = out.resolve("restored-stage.bin");
        writeBin(recovered, checked);
        sameBytes(source, recovered);
        Files.writeString(out.resolve("stage-readback.txt"), String.join("\r\n", actual) + "\r\n");
    }

    private static String only(List<String> rows, String prefix) {
        var found = rows.stream().filter(row -> row.startsWith(prefix)).toList();
        if (found.size() != 1) throw new IllegalStateException("Expected one " + prefix);
        return found.get(0);
    }

    private static List<Integer> indices(String rendered) {
        var matches = Pattern.compile("(?:IR=|\\|)([0-9]+)@").matcher(rendered);
        List<Integer> result = new ArrayList<>();
        while (matches.find()) result.add(Integer.valueOf(matches.group(1)));
        return result;
    }

    private static void replaceLiteral(Bin bin, String rendered, int argument, int before, int after, Set<Integer> changed) {
        int position = 0;
        List<Integer> found = new ArrayList<>();
        for (int index : indices(rendered)) {
            var op = bin.getInstructions().get(index);
            if (op.getOpcodeNum() == 5) { position++; continue; }
            if (position == argument && op.getOpcodeNum() == 0 && op.getOperandNum() == before) found.add(index);
        }
        if (found.size() != 1) throw new IllegalStateException("Expected one immediate in " + rendered);
        bin.getInstructions().get(found.get(0)).setOperandNum(after);
        changed.add(found.get(0));
    }

    private static Bin readBin(Path p) throws Exception {
        Bin value = (Bin)CODEC.parse(p.toString(), CS).getData();
        value.setExtensionName("bin");
        value.setCharset(CS);
        return value;
    }

    private static void writeBin(Path file, Bin value) throws Exception {
        value.setExtensionName("bin"); value.setCharset(CS);
        new BinGenerator().generate(file.toString(), value, CS);
    }

    private static void buildIdleEnemy(Path source, Path flat, Path out, CCpuEventMove idle) throws Exception {
        Mek actor = (Mek)CODEC.parse(source.toString(), CS).getData();
        Mek original = (Mek)CODEC.parse(source.toString(), CS).getData();
        var json = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        for (var row : actor.getMekAiInfoList()) {
            var events = row.getCpuEventList();
            var firstMove = events.stream().filter(CCpuEventMove.class::isInstance).findFirst().orElseThrow();
            for (var event : events) {
                event.setActivationProbability(0);
                event.setActivationProbabilityWhenCounter(0);
            }
            // Native mode 0 sets the next motion to standing. Both selection weights on every other event are zero.
            var stop = json.convertValue(idle, CCpuEventMove.class);
            stop.setActivationRangeMin(-999);
            stop.setActivationRangeMax(-999);
            stop.setAttackProbabilityCorrection(0);
            events.set(events.indexOf(firstMove), stop);
        }
        Path generated = flat.resolve(source.getFileName());
        CODEC.generate(generated.toString(), actor, CS);
        Mek checked = (Mek)CODEC.parse(generated.toString(), CS).getData();
        for (int i = 0; i < original.getMekAiInfoList().size(); i++) {
            var actual = checked.getMekAiInfoList().get(i).getCpuEventList();
            var rows = original.getMekAiInfoList().get(i).getCpuEventList();
            var eligible = actual.stream().filter(e -> e.getActivationProbability() != 0 || e.getActivationProbabilityWhenCounter() != 0).toList();
            if (actual.size() != rows.size() || eligible.size() != 1 || !(eligible.get(0) instanceof CCpuEventMove move)
                    || move.getMoveType() != 0 || move.getMoveSpeed() != 0 || move.getJumpType() != 0)
                throw new IllegalStateException("Expected one stationary action in each original AI program");
            checked.getMekAiInfoList().get(i).setCpuEventList(rows);
        }
        Path restored = out.resolve(source.getFileName());
        CODEC.generate(restored.toString(), checked, CS);
        sameBytes(source, restored);
        System.out.println(source.getFileName() + " retained CPU event counts "
                + original.getMekAiInfoList().stream().map(row -> row.getCpuEventList().size()).toList());
    }

    private static void sameBytes(Path expected, Path actual) throws Exception {
        if (Files.mismatch(expected, actual) != -1) throw new IllegalStateException("Binary round-trip failed for " + expected);
    }
}
