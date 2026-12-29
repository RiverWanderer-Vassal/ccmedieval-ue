// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;
import ccue.engine.Msg;

import ccmue.engine.*;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.*;
import javax.sound.sampled.*;

/**
 * Sound effects from the v4 module (card flip, dice, shuffle, marching feet), played as they are. Driven by the new
 * log entries since the last screen refresh, so loading or rebuilding a game is silent.
 */
public final class Sounds {
  private Sounds() {}
  private static final Map<String, byte[]> DATA = new HashMap<>();
  private static int heard = -1;
  private static Game heardGame;

  /** Called on every refresh: plays the sounds for log entries added since last time (at most one of each per batch). */
  public static void update(Game g) {
    List<Msg> log = g.logMsgs();
    if (g != heardGame && heardGame != null && heard >= 0 && log.size() >= heard && log.size() - heard <= 30) heardGame = g;   // same game rebuilt by an action
    if (g != heardGame || heard < 0 || log.size() < heard || log.size() - heard > 30) { heardGame = g; heard = log.size(); return; }
    if (!ViewOptions.on(ViewOptions.Opt.SOUND)) { heard = log.size(); return; }
    Set<String> done = new HashSet<>();
    int delay = 0;
    for (int i = heard; i < log.size(); i++) {
      String k = log.get(i).key;
      if (k.equals("log.plays") || k.equals("log.draws")) delay = once(done, "flip.wav", delay, 0);
      else if (k.equals("log.deckExhausted") || k.equals("log.cryHavocReshuffle")) delay = once(done, "shuffle.wav", delay, 0);
      else if (k.equals("log.moves") || k.equals("log.retreats") || k.equals("log.retreatsOnlyWay") || k.equals("log.evadeStep") || k.equals("log.momentum") || k.equals("log.cavExtra") || k.equals("log.leaderEvades"))
        delay = once(done, "move_foot.wav", delay, 0);
      else if (k.equals("log.roll") || k.equals("log.rollLeader") || k.equals("log.cardRoll") || k.equals("log.leaderCheck") || k.equals("log.marshCheck") || k.equals("log.rampageRoll") || k.equals("log.escape"))
        delay = once(done, "roll_dice.wav", delay, 0);
    }
    heard = log.size();
  }
  private static int once(Set<String> done, String name, int delay, int gap) {
    if (!done.add(name)) return delay;
    int at = delay + gap; play(name, at); return at;
  }

  /** While a film is made (GameFilm): every sound heard, {time on the film clock, name, gain dB}, for its sound track
   *  (core FilmRun.Host.heard); nothing is played aloud. */
  public static volatile List<Object[]> heardInFilm;
  /** A film's sound effects (Make video's "Sound effects"); off, its track carries the music alone. */
  public static volatile boolean filmEffects = true;
  public static void play(String name, int delayMs) {
    List<Object[]> film = heardInFilm;
    if (film != null && !filmEffects && !name.startsWith("film_")) return;   // Make video's "Sound effects" off: the music only
    if (film != null) { synchronized (film) { film.add(new Object[] { ccue.show.Clock.now() + Math.max(0, delayMs), name, 0f }); } return; }
    pendingUntil = Math.max(pendingUntil, System.currentTimeMillis() + Math.max(0, delayMs) + 150);
    if (delayMs <= 0) { start(name); return; }
    javax.swing.Timer t = new javax.swing.Timer(delayMs, e -> start(name)); t.setRepeats(false); t.start();
  }
  /** When the last sound already scheduled starts (ms clock): moves from a turn-based game's server wait for it, so a
   *  turn's sounds never ring before the hits of the fight before it (as CCN UE). */
  static volatile long pendingUntil;
  public static boolean pending() { return System.currentTimeMillis() < pendingUntil; }
  private static void start(String name) {
    byte[] b = bytes(name); if (b == null) return;
    new Thread(() -> {
      try (AudioInputStream in = AudioSystem.getAudioInputStream(new ByteArrayInputStream(b))) {
        Clip c = AudioSystem.getClip(); c.open(in);
        c.addLineListener(ev -> { if (ev.getType() == LineEvent.Type.STOP) c.close(); });
        c.start();
      } catch (Exception | LinkageError ignored) { }   // no audio device: stay silent
    }, "ccmue-sound").start();
  }
  /** A sound's bytes (a .wav in the art), or null. */
  static byte[] data(String name) { return bytes(name); }
  private static synchronized byte[] bytes(String name) {
    return DATA.computeIfAbsent(name, n -> {
      try (InputStream in = Art.stream(n)) { return in == null ? null : in.readAllBytes(); } catch (Exception e) { return null; }
    });
  }
}
