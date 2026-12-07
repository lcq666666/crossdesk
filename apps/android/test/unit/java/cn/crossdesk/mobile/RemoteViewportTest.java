package cn.crossdesk.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class RemoteViewportTest {

    @Test
    public void defaultsToFixedPictureAndPreventsPointerEdgePanAtOneX() {
        RemoteViewport viewport = new RemoteViewport();
        assertTrue(viewport.fixedPicture());
        viewport.fit(1080, 2400, 1920, 1080);

        assertEquals(0f, viewport.offsetX(), 0.001f);
        assertEquals(0f, viewport.offsetY(), 0.001f);

        viewport.panForPointer(0.95f, 0.99f, 0.90f, 120f, 36f);
        assertEquals(0f, viewport.offsetX(), 0.001f);
        assertEquals(0f, viewport.offsetY(), 0.001f);

        viewport.fitMouseBar(0.5f, 0.98f, 1080f, 300f);
        assertEquals(0f, viewport.offsetX(), 0.001f);
        assertEquals(0f, viewport.offsetY(), 0.001f);
    }

    @Test
    public void enablingFixedPictureClearsExistingEdgeOrMouseBarOffset() {
        RemoteViewport viewport = new RemoteViewport();
        viewport.fit(1080, 2400, 1920, 1080);
        viewport.setFixedPicture(false);

        viewport.fitMouseBar(0.5f, 0.99f, 1080f, 400f);
        assertNotEquals(0f, viewport.offsetY(), 0.5f);

        viewport.setFixedPicture(true);
        assertTrue(viewport.fixedPicture());
        assertEquals(0f, viewport.offsetX(), 0.001f);
        assertEquals(0f, viewport.offsetY(), 0.001f);
    }
}
