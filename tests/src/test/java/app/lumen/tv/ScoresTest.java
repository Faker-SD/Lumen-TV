package app.lumen.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The scores brought up to date by themselves: which competitions are read again, and what a page then changes. */
public class ScoresTest {
    private static final long NOW = 1_800_000_000_000L;

    private static Sports.Game game(String id, String league, String state, String score, long startMs) {
        Sports.Game g = new Sports.Game();
        g.id = id;
        g.league = league;
        g.state = state;
        g.homeScore = score;
        g.awayScore = "0";
        g.startMs = startMs;
        return g;
    }

    @Test
    public void onlyCompetitionsWithAGameOn() {
        List<Sports.Game> day = Arrays.asList(game("1", "Live", "in", "1", NOW - 60_000), game("2", "Due", "pre", "", NOW - 60_000),
                game("3", "Later", "pre", "", NOW + 60_000), game("4", "Over", "post", "2", NOW - 9_000_000),
                game("5", "Never began", "pre", "", NOW - 7 * 3_600_000L));
        assertEquals("[Live, Due]", Sports.leaguesOn(day, null, NOW).toString());
        assertEquals("[Due]", Sports.leaguesOn(day, Collections.singleton("Due"), NOW).toString());
        assertTrue(Sports.leaguesOn(null, null, NOW).isEmpty());
        assertFalse(Sports.on(null, NOW));
    }

    @Test
    public void howOften() {
        assertFalse(Scores.due(NOW, NOW + 14_000, Scores.LIVE_MS));
        assertTrue(Scores.due(NOW, NOW + 15_000, Scores.LIVE_MS));
        assertTrue(Scores.due(NOW, NOW - 5_000, Scores.LIVE_MS));
    }

    @Test
    public void aGoalChangesTheSameGame() {
        Sports.Game mine = game("1", "L", "in", "0", NOW);
        String before = mine.shows();
        Sports.Game fresh = game("1", "L", "in", "1", NOW);
        fresh.homeGoals.add("Messi 23'");
        boolean[] moved = new boolean[1];
        List<Sports.Game> out = Scores.bring(Collections.singletonList(mine), Collections.singletonList(fresh), moved);
        assertSame(mine, out.get(0));
        assertEquals("1", mine.homeScore);
        assertEquals("[Messi 23']", mine.homeGoals.toString());
        assertFalse(mine.shows().equals(before));
        // the page isn't laid out again for a goal
        assertFalse(moved[0]);
        // nor does the same object lose its goals
        mine.take(mine);
        assertEquals(1, mine.homeGoals.size());
    }

    @Test
    public void begunOverNewOrGoneLaysItOutAgain() {
        Sports.Game a = game("1", "L", "pre", "", NOW), b = game("2", "L", "in", "0", NOW);
        for (List<Sports.Game> now : Arrays.asList(
                Arrays.asList(game("1", "L", "in", "0", NOW), b),
                Collections.singletonList(b),
                Arrays.asList(a, b, game("3", "L", "pre", "", NOW)))) {
            boolean[] moved = new boolean[1];
            a.state = "pre";
            assertEquals(now.size(), Scores.bring(new ArrayList<>(Arrays.asList(a, b)), now, moved).size());
            assertTrue(moved[0]);
        }
        boolean[] moved = new boolean[1];
        a.state = "pre";
        Scores.bring(Arrays.asList(a, b), Arrays.asList(b, a), moved);
        assertFalse(moved[0]);
    }

    @Test
    public void aGameNeverBroughtUpToDateIsNotToCome() {
        Sports.Game g = game("a", "Club Friendlies", "pre", "", NOW - 7 * 3_600_000L);
        g.sport = "Soccer";
        assertTrue(Sports.lost(g, NOW));
        g.clock = "Delayed";
        assertFalse(Sports.lost(g, NOW));
        g.clock = "";
        g.sport = "Tennis";
        assertFalse(Sports.lost(g, NOW));
        g.sport = "Soccer";
        g.state = "in";
        assertFalse(Sports.lost(g, NOW));
        g.state = "pre";
        g.startMs = NOW - 3_600_000L;
        assertFalse(Sports.lost(g, NOW));
    }

    @Test
    public void aGameNoDayHasIsKeptByItself() {
        Sports.keepNew(Collections.singletonList(game("loose:1", "L", "in", "3", NOW)));
        assertEquals("3", Sports.now("loose:1").homeScore);
        assertEquals(null, Sports.now("not there"));
    }

    @Test
    public void whatIsOnIsAskedFirstThenHisOrder() {
        Sports.League nfl = new Sports.League("a", "NFL", "Football"), epl = new Sports.League("b", "Premier League", "Soccer"), nba = new Sports.League("c", "NBA", "Basketball"),
                mls = new Sports.League("d", "MLS", "Soccer"), off = new Sports.League("e", "Off", "Soccer");
        long now = 1_000_000_000L;
        Sports.Game on = new Sports.Game(), later = new Sports.Game();
        on.league = "NBA";
        on.state = "in";
        later.league = "MLS";
        later.state = "pre";
        later.startMs = now + 3_600_000;
        java.util.List<String> got = new java.util.ArrayList<>();
        for (Sports.League l : Sports.inTurn(java.util.Arrays.asList(nfl, off, epl, nba, mls), java.util.Arrays.asList(on, later),
                java.util.Arrays.asList("Off", "Premier League", "NFL", "MLS", "NBA"), java.util.Collections.singleton("Off"), now)) got.add(l.name);
        assertEquals(java.util.Arrays.asList("NBA", "MLS", "Premier League", "NFL", "Off"), got);
        // nothing seen yet: his order alone
        assertEquals("Premier League", Sports.inTurn(java.util.Arrays.asList(nfl, epl), null, java.util.Arrays.asList("Premier League"), new java.util.HashSet<>(), now).get(0).name);
    }
}
