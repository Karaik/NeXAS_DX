package com.giga.nexas.controller;

import com.giga.nexas.dto.bsdx.bin.consts.Operand;
import com.giga.nexas.dto.bsdx.bin.consts.OperandDocEntry;
import com.giga.nexas.dto.bsdx.bin.consts.OperandDocRegistry;
import javafx.application.Platform;
import javafx.geometry.BoundingBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.control.skin.TextAreaSkin;

import java.util.regex.Pattern;

/** Only allocate a popup and load the operand catalog when there is a real selection to describe. */
final class BinEditorHelp {
    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private final TextArea area;
    private Tooltip tooltip;
    private boolean enabled;
    private boolean scheduled;

    BinEditorHelp(TextArea area) {
        this.area = area;
        area.selectionProperty().addListener((obs, previous, selection) -> {
            hide();
            if (!enabled || scheduled || selection.getLength() == 0 || !area.isFocused()) return;
            scheduled = true;
            Platform.runLater(this::show);
        });
        area.focusedProperty().addListener((obs, old, focused) -> {
            if (!focused) hide();
        });
        area.scrollLeftProperty().addListener((obs, old, value) -> hide());
        area.scrollTopProperty().addListener((obs, old, value) -> hide());
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
        hide();
    }

    void hide() {
        if (tooltip != null) tooltip.hide();
    }

    private void show() {
        scheduled = false;
        if (!enabled || !area.isFocused() || area.getScene() == null
                || !(area.getSkin() instanceof TextAreaSkin skin)) return;
        var owner = area.getScene().getWindow();
        if (owner == null || !owner.isShowing()) return;
        var selection = area.getSelection();
        if (selection.getLength() == 0) return;
        OperandDocEntry entry = lookup(area.getSelectedText());
        if (entry == null) return;
        var end = skin.getCharacterBounds(selection.getEnd() - 1);
        var bounds = area.localToScreen(end == null ? skin.getCaretBounds() :
                new BoundingBox(end.getMinX(), end.getMinY(), end.getWidth(), end.getHeight()));
        if (bounds == null) return;
        if (tooltip == null) {
            tooltip = new Tooltip();
            tooltip.setMaxWidth(420);
            tooltip.setWrapText(true);
            tooltip.setHideOnEscape(true);
            tooltip.setAutoHide(true);
            tooltip.setConsumeAutoHidingEvents(false);
        }
        tooltip.setText(describe(entry));
        tooltip.show(area, bounds.getMinX(), bounds.getMaxY() + 6);
    }

    static OperandDocEntry lookup(String selection) {
        if (selection == null || selection.isBlank() || selection.contains("\n") || selection.contains("\r")) return null;
        String token = selection.trim();
        if (token.startsWith("call ")) token = token.substring(5).stripLeading();
        if (token.startsWith("syscall ")) token = token.substring(8).stripLeading();
        var match = NAME.matcher(token);
        return match.find() ? OperandDocRegistry.findByName(match.group()) : null;
    }

    /**
     * The research CSV also contains IDs for other engines. Use the actual BSDX opcode from
     * the enum, including for aliases such as EraseMek (542). The two priority calls consume
     * three values in the BSDX dispatcher despite the legacy one-parameter annotation.
     */
    static String describe(OperandDocEntry entry) {
        Operand op = Operand.valueOf(entry.enumName());
        String arity = switch (op) {
            case SetMapObjLockPriority, SetMekLockPriority -> "3";
            default -> entry.paramCount();
        };
        String heading = op.name() + "(" + arguments(op, arity) + ")\nCALL " + op.code + " (0x"
                + Integer.toHexString(op.code).toUpperCase(java.util.Locale.ROOT) + ")";
        String parameters = arity == null || arity.isBlank() ? "" :
                "   /   " + arity + ("1".equals(arity) ? " parameter" : " parameters");
        String detail = switch (op) {
            case Random -> "Return a random integer from zero up to, but excluding, the supplied bound.";
            case FadeIn -> "Fade in the scene. Hell stages use this to reveal the map.";
            case SEPlay -> "Play a sound effect. The first argument is its resource name.";
            case StartCountdown -> "Start a countdown in frames. 60 frames equal one second.";
            case EnterBattleEsStory -> "Enter a battle in ES or Story mode.";
            case ShowOpenCombat -> "Show the opening combat banner.";
            case GetDifficulty -> "Return the current difficulty, from 0 (Very Easy) to 4 (Very Hard).";
            case HellLoadMekFollow21D21E -> "Hell loading step used after unit resource changes.";
            case HellLoadMekFollow21D -> "Wait for pending resource loads before deployment.";
            case LoadMap -> "Load the map identified by the first argument.";
            case InitDeployTama -> "Deploy a map object. Supply its slot, WAZ file and entry IDs, X, Y, height and flag.";
            case ActivateMapObjSlot -> "Activate a built-in map object slot for later changes.";
            case SetMapObjLockPriority, SetMekLockPriority -> "Set lock-on priority for a slot, team and priority value.";
            case SetMapObjWeaponInterference -> "Set weapon interaction for the object. Zero disables interaction.";
            case GetMapObjHealthPercent -> "Return a map object's remaining HP as a percentage.";
            case MoveMapObj -> "Move a map object. The second parameter is uncertain. Large values may stall movement.";
            case MapObjVariant256, MapObjVariant257, MapObjVariant281, MapObjVariant28B ->
                    "Map object operation. Its exact behavior is still under investigation.";
            case HideMapObj -> "Hide the map object in the specified slot.";
            case CreateMapObjAfterimage -> "Create an afterimage for a map object.";
            case CreateMekWithoutDeploy -> "Prepare a unit. Deploy it later with DeployCreatedMek or MidDeployPreparedMek.";
            case ClearMekBySlot -> "Remove the unit in the specified slot.";
            case DeployCreatedMek -> "Deploy a prepared unit. The angle is in degrees.";
            case SetMekHealthClampedA, SetMekHealthClampedATimes10 -> "Set HP without exceeding the unit's maximum HP.";
            case SetMekHealthByLevelA, SetMekHealthByLevelATimes10 -> "Set level-scaled HP including player plug-in bonuses.";
            case GetMekHealthValue -> "Return the unit's current HP.";
            case GetMekHealthPercent, GetMekHealthPercentAlt -> "Return the unit's remaining HP as a percentage.";
            case GetMekHealthMax -> "Return the unit's maximum HP.";
            case LoadMek -> "Load unit resources. The first argument is the unit ID and the third selects its AI.";
            case EraseMek -> "Release unit resources. Use the same arguments as the corresponding LoadMek call.";
            case SetPlayerWeaponSlot -> "Assign a weapon to a player slot.";
            case ClearPlayerWeaponSlot -> "Clear the player's weapon slots.";
            case InitDeployMek -> "Deploy a unit. Teams use 0, 1 or 2. Angles are in degrees. "
                    + "Unit ID -1 selects the player.";
            case ClearMekInfo -> "Clear unit information for the given slot.";
            case IsMekAlive -> "Return 1 if the unit in the specified slot is alive, otherwise 0.";
            case SetMekPosition -> "Move a unit to the given X, Y and height.";
            case SetMekAngle -> "Change the unit's facing using its slot and two angle arguments.";
            case SetMekTextureModeA, SetMekTextureModeB, SetMekTextureModeC, SetMekTextureModeD ->
                    "Unit appearance parameters that change with weapon use. Their exact effect is unconfirmed.";
            case ScaleMek -> "Scale the unit. A value of 100 restores its normal size.";
            case SetMekHealth, SetMekHealthVariantA -> "Set the unit's HP using its slot and the new value.";
            case SetMekHealthVariantATimes10, SetMekHealthHellDefault -> "Set the unit's HP in units of ten.";
            case AddMekHealth, AddMekHealthTimes10 -> "Adjust current HP for the specified slot.";
            case AddMekHealthMax, AddMekHealthMaxTimes10 -> "Adjust maximum HP for the specified slot.";
            case SetMekEnergy -> "Set energy for the specified slot. A full bar is 100.";
            case SetMekAi -> "Assign an AI profile to the specified slot.";
            case SetMekLevel -> "Set the unit's level.";
            case SetMekAutoHoverHeight -> "Set the maximum automatic hover height.";
            case SetMekTransparencyMode -> "Zero switches to the transparent mode. The alternate mode is unconfirmed.";
            case SetMekTransparency -> "A transparency of 100 hides the unit. The third parameter is unconfirmed.";
            case SetMekWeaponAffectMode -> "A nonzero value blocks weapon effects on this unit.";
            case SetMekExplodeAfterTime -> "Trigger a unit explosion after the specified delay.";
            case SetMekExplodeOnDeathMode -> "A nonzero value suppresses the explosion on defeat.";
            case SetMekBuff -> "Set the selected buff value for a unit slot.";
            case AddMekBuff -> "Add to the selected buff value for a unit slot.";
            case GetMekInitialX -> "Return the initial X coordinate.";
            case GetMekInitialY -> "Return the initial Y coordinate.";
            case GetMekInitialZ -> "Return the initial height.";
            case SetMekLandingMotion -> "Configure landing motion. Existing scripts use a negative height.";
            case HideMekUntilAction -> "Hide the unit until it acts.";
            case CreateMekAfterimage -> "Create an afterimage for the selected slot.";
            case SetMekAfterimageEffectRecovery -> "Set how long the afterimage takes to recover.";
            case SetMekAfterimageEffectRetreat -> "Set how long the afterimage takes to disappear.";
            case MidDeployMek, MidDeployPreparedMek -> "Deploy when the team count falls to the threshold or below. "
                    + "The delay is in frames (60 per second). Spawn points 0, 1 and 2 are the triangle vertices. "
                    + "Negative values choose randomly and values above 2 use point 0.";
            case SetCondition -> "IDs below 50 indicate victory, higher IDs indicate defeat. "
                    + "Set the last argument to -1 to track the condition without ending the battle. "
                    + "Common tests include elapsed time (0), countdown (1), unit slot (5), team (6), remaining units (7), "
                    + "map object (19) and remaining objects (21).";
            case GetConditionRelated -> "Read the specified battle condition.";
            case IsConditionSatisfied -> "Return 1 when the registered battle condition is satisfied.";
            default -> "";
        };
        return detail.isEmpty() ? heading + parameters : heading + parameters + "\n" + detail;
    }

    private static String arguments(Operand op, String arity) {
        return switch (op) {
            case Random -> "upperBound";
            case SEPlay -> "soundName, b, c, d, e";
            case StartCountdown -> "frames";
            case LoadMap -> "mapId, b, c";
            case InitDeployTama -> "slot, wazFile, entry, x, y, height, flag";
            case SetMapObjLockPriority, SetMekLockPriority -> "slot, team, priority";
            case SetMapObjWeaponInterference -> "slot, enabled";
            case MoveMapObj -> "slot, b, x, y, height";
            case HideMapObj, HideMekUntilAction, SetMekTextureModeB, SetMekTextureModeD -> "slot, b, c";
            case CreateMapObjAfterimage, CreateMekAfterimage, SetMekTextureModeA -> "slot, b, c, d";
            case CreateMekWithoutDeploy -> "slot, team, unitId, level";
            case DeployCreatedMek -> "slot, x, y, height, angle";
            case SetMekHealthClampedA, SetMekHealthByLevelA, SetMekHealthVariantA,
                    SetMekHealth, AddMekHealth, AddMekHealthMax -> "slot, hp";
            case SetMekHealthClampedATimes10, SetMekHealthByLevelATimes10,
                    SetMekHealthVariantATimes10, SetMekHealthHellDefault,
                    AddMekHealthTimes10, AddMekHealthMaxTimes10 -> "slot, hpInTens";
            case LoadMek, EraseMek -> "unitId, b, aiId, d";
            case InitDeployMek -> "slot, team, unitId, level, x, y, height, angle";
            case ActivateMapObjSlot, GetMapObjHealthPercent, ClearMekBySlot, ClearMekInfo, IsMekAlive,
                    GetMekHealthValue, GetMekHealthPercent, GetMekHealthPercentAlt, GetMekHealthMax,
                    GetMekInitialX, GetMekInitialY, GetMekInitialZ -> "slot";
            case SetMekPosition -> "slot, x, y, height";
            case SetMekAngle -> "slot, angle1, angle2";
            case SetMekTextureModeC -> "slot, b";
            case ScaleMek -> "slot, percent";
            case SetMekEnergy -> "slot, energy";
            case SetMekAi -> "slot, aiId";
            case SetMekLevel -> "slot, level";
            case SetMekAutoHoverHeight -> "slot, maxHeight";
            case SetMekTransparencyMode -> "slot, mode";
            case SetMekTransparency -> "slot, transparency, c";
            case SetMekWeaponAffectMode, SetMekExplodeOnDeathMode -> "slot, disabled";
            case SetMekExplodeAfterTime, SetMekAfterimageEffectRecovery, SetMekAfterimageEffectRetreat -> "slot, delay";
            case SetMekBuff, AddMekBuff -> "slot, buffId, amount";
            case SetMekLandingMotion -> "slot, height, c";
            case MidDeployMek -> "threshold, delay, team, unitId, level, hpPercent, point, height, aiId, j";
            case MidDeployPreparedMek -> "threshold, delay, slot, point, height, f";
            case SetCondition -> "id, flags, test, target, e, result";
            case GetConditionRelated, IsConditionSatisfied -> "id";
            default -> switch (arity) {
                case "0" -> "";
                case "1" -> "a";
                case "2" -> "a, b";
                case "3" -> "a, b, c";
                case "5" -> "a, b, c, d, e";
                default -> "...";
            };
        };
    }
}
