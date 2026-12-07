package cn.crossdesk.mobile;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class DeviceOverviewAndQuickLaunchTest {

    @Test
    public void partitionsDevicesIntoOnlineAndOfflineGroups() throws Exception {
        JSONArray list = new JSONArray()
                .put(new JSONObject().put("id", "111222333").put("name", "PC-A"))
                .put(new JSONObject().put("id", "444555666").put("name", "PC-B"))
                .put(new JSONObject().put("id", "192.168.1.50:52888").put("name", "LAN-PC"));

        DeviceOverviewModel.GroupedDevices grouped =
                DeviceOverviewModel.partition(list, id -> "111222333".equals(id));
        assertEquals(1, grouped.online.size());
        assertEquals("111222333", grouped.online.get(0).getString("id"));
        assertEquals(2, grouped.offline.size());
    }

    @Test
    public void quickLaunchItemsRoundTripThroughJson() {
        List<DeviceOverviewModel.QuickLaunchItem> presets = DeviceOverviewModel.defaultPresets();
        presets.add(new DeviceOverviewModel.QuickLaunchItem("custom_1", "微信", "command", "WeChat"));

        String json = DeviceOverviewModel.serializeQuickLaunch(presets);
        List<DeviceOverviewModel.QuickLaunchItem> restored = DeviceOverviewModel.parseQuickLaunch(json);
        assertEquals(presets.size(), restored.size());
        assertEquals("custom_1", restored.get(restored.size() - 1).id);
        assertEquals("WeChat", restored.get(restored.size() - 1).command);
    }
}
