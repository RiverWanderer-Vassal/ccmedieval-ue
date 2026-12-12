// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

/**
 * Which build this is (as CCA, CCN and CCSB UE; Mark, 3 Dec 2026): the full module, or the Guest Module. The Guest Module is the same code, name
 * and version, packaged by `tools/package.sh <ver> --guest` WITHOUT the set-up code (ccmue.vassal.Setup), the computer
 * player and the scenario library: it joins games and opens the games it is sent, which carry their scenario's text. So
 * it is the Guest because it cannot set up a game, not because a file says so.
 * Possibly core (cc-ue-core docs/seeding.md): the build switch and its check.
 */
public final class Edition {
  private Edition() { }
  /** The Guest Module: the set-up code is not in the package. Found by loading the class (as the module does to start a
   *  game), not as a resource: VASSAL's module class loader does not serve class files as resources (0.1.38 bug: the
   *  full module took itself for the Guest and showed no scenarios). */
  public static final boolean GUEST = !setupPresent();
  static boolean setupPresent() {
    try { Class.forName("ccmue.vassal.Setup", false, Edition.class.getClassLoader()); return true; }
    catch (ClassNotFoundException | LinkageError e) { return false; }
  }
}
