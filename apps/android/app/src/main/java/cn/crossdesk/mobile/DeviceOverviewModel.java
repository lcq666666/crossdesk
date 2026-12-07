package cn.crossdesk.mobile;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Groups controllable devices into online/offline sections and manages quick-launch shortcuts. */
final class DeviceOverviewModel {
    static final class GroupedDevices {
        final List<JSONObject> online = new ArrayList<>();
        final List<JSONObject> offline = new ArrayList<>();
    }

    static GroupedDevices partition(JSONArray records, java.util.function.Predicate<String> isOnline) {
        GroupedDevices result = new GroupedDevices();
        if (records == null) return result;
        for (int i = 0; i < records.length(); i++) {
            JSONObject item = records.optJSONObject(i);
            if (item == null) continue;
            String id = item.optString("id");
            if (id.isEmpty()) continue;
            if (isOnline != null && isOnline.test(id)) result.online.add(item);
            else result.offline.add(item);
        }
        return result;
    }

    static final class QuickLaunchItem {
        final String id;
        final String label;
        final String action; // "terminal", "explorer", "taskmgr", "desktop", "command"
        final String command;

        QuickLaunchItem(String id, String label, String action, String command) {
            this.id = id;
            this.label = label;
            this.action = action;
            this.command = command == null ? "" : command;
        }

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", id);
                obj.put("label", label);
                obj.put("action", action);
                obj.put("command", command);
            } catch (Exception ignored) { }
            return obj;
        }

        static QuickLaunchItem fromJson(JSONObject obj) {
            if (obj == null) return null;
            String id = obj.optString("id");
            String label = obj.optString("label");
            String action = obj.optString("action");
            if (id.isEmpty() || label.isEmpty() || action.isEmpty()) return null;
            return new QuickLaunchItem(id, label, action, obj.optString("command", ""));
        }
    }

    static List<QuickLaunchItem> parseQuickLaunch(String json) {
        List<QuickLaunchItem> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                QuickLaunchItem item = QuickLaunchItem.fromJson(array.optJSONObject(i));
                if (item != null) out.add(item);
            }
        } catch (Exception ignored) { }
        return out;
    }

    static String serializeQuickLaunch(List<QuickLaunchItem> items) {
        JSONArray array = new JSONArray();
        if (items != null) {
            for (QuickLaunchItem item : items) {
                if (item != null) array.put(item.toJson());
            }
        }
        return array.toString();
    }

    static List<QuickLaunchItem> defaultPresets() {
        List<QuickLaunchItem> presets = new ArrayList<>();
        presets.add(new QuickLaunchItem("terminal", "打开终端", "terminal", ""));
        presets.add(new QuickLaunchItem("explorer", "文件资源管理器", "explorer", ""));
        presets.add(new QuickLaunchItem("taskmgr", "任务管理器", "taskmgr", ""));
        presets.add(new QuickLaunchItem("notepad", "记事本", "command", "notepad"));
        return presets;
    }
}
