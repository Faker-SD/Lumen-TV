package app.lumen.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** An add-on's event is the game pressed (the owner, 2026-12-27: pressing a game opens its first add-on). */
public class AddonEventsTest {
    @Test public void bothSidesNamed() {
        assertTrue(AddonEvents.isGame("LIVE: Oklahoma City Thunder vs. Houston Rockets", "Houston Rockets", "Oklahoma City Thunder", "HOU", "OKC"));
        assertFalse(AddonEvents.isGame("Los Angeles Clippers vs Houston Rockets", "Houston Rockets", "Los Angeles Lakers", "HOU", "LAL"));
    }
}
