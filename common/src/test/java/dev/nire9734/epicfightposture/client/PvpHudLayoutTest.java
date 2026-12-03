package dev.nire9734.epicfightposture.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PvpHudLayoutTest {
    @Test void defaultLayoutReservesSpaceAboveBars() {
        int w = 400, h = 240;
        int x = w - 120, y = h - 10;
        int top = PvpHudLayout.barTop(y);
        assertEquals(4, y - (top + PvpHudLayout.HEIGHT));
        int passiveLift = PvpHudLayout.skillLift(x,y,w-70,h-36,24);
        int innateLift = PvpHudLayout.skillLift(x,y,w-42,h-48,32);
        assertEquals(18,passiveLift);
        assertEquals(18,innateLift);
        assertTrue(h-36+24-passiveLift <= top-PvpHudLayout.ICON_GAP);
        assertTrue(h-48+32-innateLift <= top-PvpHudLayout.ICON_GAP);
    }
    @Test void distantCustomIconsStayInPlace() {
        assertEquals(0,PvpHudLayout.skillLift(280,230,10,200,24));
        assertEquals(0,PvpHudLayout.skillLift(280,230,320,100,24));
    }
}
