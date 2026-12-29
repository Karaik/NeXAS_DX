package com.giga.nexas.stage.game;

import com.giga.nexas.dto.bsdx.dat.parser.DatParser;
import com.giga.nexas.transfer.bfe2bsdx.menu.plugins.BattlePlugin;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** 旧包只有早退或四个平铺升级。新版子节点必须与镜头逻辑一起安装，不能混用旧程序。 */
final class PluginCompatibility {
    private PluginCompatibility() {}

    static boolean check(PacIndex mod, boolean upgrades, boolean camera, List<String> errors) {
        if (!mod.contains("PlugIn.dat") || !mod.contains("PlugInList.dat")) return false;
        try {
            var parser = new DatParser();
            var table = parser.parse(mod.read("PlugIn.dat"), "PlugIn.dat", "windows-31j").getData();
            var positions = parser.parse(mod.read("PlugInList.dat"), "PlugInList.dat", "windows-31j").getData();
            var order = new ArrayList<Integer>();
            for (var entry : positions) order.add((Integer) entry.get(0));
            int expected = camera ? 315 : upgrades ? 311 : 307;
            if (table.size() != expected || order.size() != expected - 4 || order.stream().distinct().count() != order.size()) {
                errors.add("This executable and the plug-in menu are from different builds");
                return false;
            }
            for (var item : BattlePlugin.values()) {
                int id = item.id();
                if (id >= expected) continue;
                var row = table.get(id);
                int type = camera ? item.type() : 1;
                int anchor = camera || item == BattlePlugin.EARLY_EXIT ? item.after() : id - 1;
                int index = order.indexOf(id);
                String picture = camera ? item.image() : "【" + item.title() + "】.png";
                if (index <= 0 || order.get(index - 1) != anchor || !row.get(0).equals(type)
                        || !row.get(5).equals(item.price()) || !row.get(6).equals(item.title()) || !mod.contains(picture)) {
                    errors.add("Incorrect plug-in row or missing image · " + id);
                    return false;
                }
                if (type == 3) {
                    int parent = index - 1;
                    while (parent >= 0 && table.get(order.get(parent)).get(0).equals(3)) parent--;
                    if (parent < 0 || !item.parent().equals(table.get(order.get(parent)).get(6))) {
                        errors.add("Incorrect plug-in parent · " + id);
                        return false;
                    }
                }
            }
            return true;
        } catch (IOException | RuntimeException error) {
            errors.add("Cannot read the battle plug-in menu");
            return false;
        }
    }
}
