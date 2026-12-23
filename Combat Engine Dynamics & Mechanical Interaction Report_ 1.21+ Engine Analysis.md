### Combat Engine Dynamics & Mechanical Interaction Report: 1.21+ Engine Analysis

Evaluating the structural interdependencies of player velocity vectors, knockback scaling parameters, hit-delay timing windows, and hurtbox manipulation within the 1.21+ combat engine. Designed for competitive game analysts evaluating engine combat behavior, this breakdown models the physical and execution protocols governing spatial control, sprint-reset modulation, netcode timing interactions, vertical trade hierarchies, and tactical state transitions.

#### 1\. Core Engine Variables: Velocity, Momentum, and Reach Mechanics

Player positioning in modern sword combat is governed by dynamic vector physics where effective melee reach and knockback forces are continuously modified by movement states. Operational reach and knockback vectors vary dynamically based on directional velocity, acceleration, and relative spatial orientations between combatants.

##### 1.1 Vector Momentum and Reach Scaling

In the 1.21+ engine, effective melee reach is tied directly to forward momentum. When a player moves forward relative to a target, their forward directional vector extends the spatial registration boundary of their attack hitbox relative to the target's hurtbox. Consequently, an attacking player executing forward sprint movement gains reach priority over an opponent who is stationary or moving backward.  
To counter passive baiting and mitigate opponent reach advantages, forward momentum can be maximized using specialized movement sequences:

* **Forward Sprinting:**  Establishes the baseline positive momentum vector required to extend hit range and claim reach priority over stationary or retrograding targets.  
* **Double Jumping:**  Executing a double jump builds rapid forward momentum. This aggressive vector forces an opponent to react immediately, effectively neutralizing distance-baiting tactics and placing the opponent into a spatial disadvantage. However, unvaried double-jump approaches leave the player vulnerable to predictable counter-attacks.  
* **S-Holding vs. Turnback Movement:**  While holding the backward input (S) applies backward velocity while maintaining target sightlines, executing a Turnback Movement—turning the player character 180 degrees to sprint directly away—serves as an amplified backward repositioning vector. Turnback movement covers backward distance significantly faster than holding S, enabling rapid emergency disengagement or setups for fake turnback counter-attacks, though it incurs the operational trade-off of total target sightline loss (a 180-degree visual blackout).

Movement Type,Directional Velocity & Reach,Visibility Tradeoff,Tactical Function  
Forward Sprint,High Forward Velocity; maximum reach extension and priority over static targets,Full visual tracking,Baseline engagement and combo initiation  
Double Jump,High Forward & Vertical Buildup; overrides spatial distance baits,Full visual tracking,Forcing opponent reactions; breaking passive spatial baits  
S-Hold,"Low Backward Velocity; reduced reach, absorbs incoming momentum vectors",Full visual tracking,Controlled spatial decay; stun optimization via S-tapping  
Turnback,"High Backward Velocity; maximum backward rate, complete loss of reach",Zero target visibility (180-degree blind spot),Rapid emergency disengagement; fake-turnback crit setups

##### 1.2 Lateral Strafe Physics and Resistance Force Modeling

Lateral movement (inputs A or D) alters the resistance force vectors calculated by the combat engine during hit registration:

* **Resistance Force Reduction & Knockback Taken:**  When a player strafes, their movement vector deviates from a straight line relative to the incoming attack vector. This lateral deviation reduces the player's directional resistance force against incoming hits, causing the strafing player to take increased knockback distance upon impact.  
* **Target Deviation & Knockback Dealt:**  The identical physical rule applies inversely when attacking while lateral strafing. Because lateral movement forces the opponent's trajectory to deviate relative to the attacker's line of engagement, hits delivered while strafing impart increased knockback distance to the target.  
* **Close-Range Tracking Destabilization:**  At ultra-close operational range, the defensive penalty of taking increased knockback is offset by manual tracking limitations. Rapid lateral movement across an opponent's near-field vision severely destabilizes their manual aiming precision and spatial tracking, causing them to miss tracking adjustments.  
* **3-Block & Long-Range Neutral Mechanics:**  Lateral strafing is extensively deployed during 3-block range baiting sequences to amplify applied knockback while making the attacker's hurtbox difficult to hit. In long-range neutral 3-block engagements, attempting a 3-block trade yields a double-hit advantage even on a failed attempt. Furthermore, jumping for a critical hit at long range protects against an opponent's double-hit follow-up because the jumping attacker lands closer to the ground upon impact, denying the opponent's double-hit timing window.

#### 2\. Sprint-Reset Physics and Knockback Modulation

Knockback modulation within the combat engine is governed strictly by the state of the attacker's sprint flag upon hit registration, alongside the mechanical inputs used to reset that flag between sequential attacks.

##### 2.1 The 40% Knockback Modifier and Reset Triggers

The core engine requirement for initiating and sustaining melee combinations relies on a precise knockback scalar: landing an attack while the player character is in an active sprint state reduces applied knockback by exactly 40% (retaining 60% of base knockback). This reduced knockback prevents the target from being launched out of melee range, thereby creating the spatial condition required to initiate a combo chain.  
However, only the initial sprint hit applies this 40% knockback reduction modifier. Subsequent un-reset attacks delivered while continuing to hold forward sprint fail to reapply the reduction modifier, causing the target to take full knockback and escape combo range. To maintain a combo, the player must perform a sprint reset between hits to clear and re-arm the sprint hit flag.  
Sprint-reset techniques vary in execution cadence, stun duration, and momentum conservation:

* **Pausing W-Taps:**  Executed by briefly releasing W with a delayed cadence. Generates the lowest stun duration but allows the attacker to maintain controlled forward velocity to follow up when an opponent attempts to back out of range.  
* **Normal W-Taps:**  Executed with standard rhythmic releases of W. Delivers slightly higher stun duration than pausing variants while maintaining adequate momentum to pursue targets.  
* **S-Taps:**  Executed by tapping S during the reset window. Cancels all forward momentum to apply maximum target stun duration. Because tapping S eliminates forward momentum, it offers zero pursuit or follow-up potential against targets backing out, but serves as an absolute counter against opponent jump resets and non-receding targets.

##### 2.2 Sweep Engine Interactions and Reset Failure Modes

Failing to properly cycle the sprint state flag introduces an engine failure state:

* **Unintended Sweep Trigger:**  If an attack is registered while holding forward movement without interrupting the sprint state, the engine defaults to executing a low-damage sweep attack, visually indicated by sweeping particle marks.  
* **Tactical Sweep Variants:**  When deliberately un-reset, the sweep mechanic can be adapted into operational techniques:  
* *Opponent / Neutral Sweep:*  Executed in neutral or W-holding engagements without sprint resetting to hit-select the opponent, forcing them into a poor timing window and establishing combo priority.  
* *Follow-up Sweep:*  Executed by continuing to sweep without resetting sprint when predicting an opponent will back out. The wide sweep coverage counters backward movement and interrupts incoming sprint hits via hit selection.  
* *Side Sweep:*  Executed by applying lateral inputs (A or D) during a sweep. Provides a low-risk counter to aggressive players and no-KB crits; an unsuccessful attempt trades a sweep for an incoming opponent crit, whereas success awards free counter-crits.  
* *Back Sweep:*  Executed while holding S combined with deflection timing during airborne exchanges. Stuns an airborne opponent attempting a W-release crit, setting up hit priority.  
* **Netcode Latency & Ping Differentials:**  The choice between a Back Sweep and a Falling Sprint Hit during defensive trades depends on target network latency. Back Sweeps impart lower knockback, making them optimal against low-ping targets to prevent them from being launched out of combo follow-up range. Conversely, Falling Sprint Hits deal higher knockback, making them optimal against high-ping targets to prevent immediate counter-attacks.

Sweep Variant,Key Inputs,Hit-Select & Knockback Behavior,Primary Use Case  
Opponent / Neutral,Forward Hold (W) \+ Attack,Low KB; forces hit-selection window,Neutral spacing disruption; establishing initial hit selection  
Follow-up Sweep,Continuous W \+ Rapid Attack,Wide hit boundary; low single-target KB,Countering receding targets; interrupting incoming sprint hits  
Side Sweep,Lateral (A/D) \+ Attack,Lateral displacement; minimal trade risk,Countering aggressive sprint-pushing and no-KB crit setups  
Back Sweep,Retrograde (S) \+ Deflection Timing,Moderate KB; airborne hit selection; reduced KB for low ping,Deflecting airborne crits; combo setup against low-ping targets

#### 3\. Hit-Delay Timing, Attack Charging, and Stun Engine Behavior

The engine's weapon charge meter dictates both damage output and knockback vector resolution. Modulating attack cadence alters target displacement and stun duration.

##### 3.1 Attack Charge Thresholds (\<90% vs \>90%) and Knockback Freezing

The engine enforces a strict weapon attack charge metric:

1. **Low-Charge Threshold ("Kits"):**  Registering an attack before the weapon charge meter reaches 90% or greater executes a reduced-damage low-charge hit, commonly referred to as a "kit".  
2. **Knockback Vector Freezing:**  On multiplayer network servers, landing a hit below the 90% charge threshold forces the opponent's current velocity and knockback vectors to temporarily lock or freeze in place.  
3. **Tactical Kit Utility:**  
4. *Knockback Vector Interruption:*  Freezes target trajectory mid-air or mid-knockback before they exit operational reach, allowing the attacker to establish a ground stun combo.  
5. *Incremental Damage:*  Delivers free, low-delay damage ticks during close-range tracking exchanges without resetting target spatial positioning.

##### 3.2 Cadence Modulation: Fast vs. Slow Hit Timings and Stun Duration

Attack cadence directly manipulates target displacement and stun duration:

* **Fast Hit Cadence:**  Rapidly landing attacks increases applied target stun duration. However, high-frequency hit delivery imparts cumulative velocity vectors that launch the opponent farther away. Executing rapid hits against an airborne or falling target risks juggling them out of horizontal hit range.  
* **Slow Hit Cadence:**  Delaying attack registration (such as utilizing pausing W-taps) reduces target stun duration per hit, keeping the opponent within close spatial range for sustained combo control.  
* **Hit-Select Verification and Diagnostics:**  Hit-selection timing relies on registering damage during specific micro-frames of an opponent's attack animation. Competitive analysts verify hit-registration timing by monitoring damage tilt visual feedback and using client-side jump reset modules (such as Feather Client diagnostics) during frame-by-frame VOD analysis.

#### 4\. Hurtbox Manipulation and Defensive Spatial Mechanics

Manipulating the height and volume of a player character's hurtbox provides structural mechanisms for negating enemy reach and altering attack trajectory calculations.

##### 4.1 Crouch-Dodge Dynamics and Reach Reduction

Crouching dynamically depresses the player character's upper head hurtbox:

* **Head-Targeting Negation:**  High-damage maneuvers—such as critical hits (W-release crits) and falling sprint hits—rely on aiming at the target's upper head hurtbox. Crouching lowers the head coordinate below incoming attack trajectories.  
* **Operational Reach Reduction:**  To track a crouching target, an opponent must manually tilt their pitch angle downward. Forcing an opponent to aim downward significantly degrades their maximum forward operational reach.  
* **Low-Risk Defensive Profile:**  Crouch-dodging carries minimal penalty when trapped in compromised physical positioning, during 3-block bait setups, or in low-HP (1 HP) defensive survival states ("Hail Mary" plays) where standard evasion is insufficient.

##### 4.2 Vertical Positioning and Airborne Counter-play

Airborne engagement mechanics introduce high-reward vertical hit conditions alongside distinct defensive counters:

1. **Uppercut Mechanics:**  Executing an offbeat, ascending hit against an airborne opponent. Serves as a rapid mixup alternative to time-intensive falling sprint hits to extend grounded combo strings.  
2. **Jump Resets:**  Executed at mid-distance when anticipating an opponent's stun hit. Jump resetting absorbs incoming knockback into an ascending vertical vector, neutralizing deflection stuns and establishing spatial positioning to out-trade double crits. Jump resets counter both double crits and deflections, though they remain vulnerable to well-spaced S-taps.  
3. **Sprint-Critter Counters:**  Specific counter-rules apply against sprint-critters (players executing crits while sprinting without resetting): counter W-release sprint-critters with a crit deflection; counter No-KB sprint-critters with a double crit.  
4. **Critical Hit Hierarchy & Deflections:**  
5. *W-Release Crits:*  Standard airborne critical hit while jumping; vulnerable to crit deflections (sprint-hitting the target immediately upon landing to deny falling knockback reduction).  
6. *No-KB Crits:*  Executing a critical hit while holding W without jumping. Eliminates the vertical airborne knockback penalty, allowing the attacker to sustain grounded positioning. Countered by double crits.  
7. *Crit Deflection \+ S-Tap:*  Combining a crit deflection with an S-tap provides sufficient stun to halt a No-KB crit chain and setup a combo.  
8. *Double Crits:*  Executing a peak-height crit immediately followed by a secondary jump crit. Out-traded by standard/W-release crits due to the timing delay required for peak-crit execution.  
9. **P-Crit Reactions:**  Reacting to an opponent whose attack cadence slows down (signaling a delayed P-crit setup):  
10. *Double Crit Reaction:*  Sprint-hitting the target before their second jump-crit lands (deflecting the setup). Countered by opponent No-KB crits.  
11. *No-KB Crit Reaction:*  If an opponent adapts to double-crit reactions with No-KB crits, executing a No-KB crit reaction out-trades their incoming attack sequence.

#### 5\. Neutral Dynamics and State-Based Strategic Protocols

Integrating vector mechanics, sprint flag states, and hurtbox positioning yields systematic operational decision trees across neutral interactions and HP differentials.

##### 5.1 Air-Trade Mechanics: Rock-Paper-Scissors Crit Matrix

Airborne critical hit exchanges operate as a cyclic counter matrix governed by hit selection, airborne knockback scaling, and vertical timing windows:

* **W-Release Crits**  are countered by  **Falling Sprint Hits**  (attacker hit-selected post-landing; loses falling knockback reduction).  
* **Falling Sprint Hits**  are countered by  **No-KB Crits**  (No-KB crit user remains grounded, absorbing vectors and out-trading).  
* **No-KB Crits**  are countered by  **W-Release Crits**  and  **Double Crits**  (elevated hitboxes allow standard/peak crits to land faster).

To break retrograding S-crit positioning, an attacker can close spatial distance using a peak-crit into a double-crit sequence, or sprint-hit the target as they walk back into the attack threshold.  
Action,Hard Counter,Counter Mechanics,Risk Profile  
W-Release Crit,Falling Sprint Hit / Crit Deflect,Target hit-selected post-landing; loses falling KB reduction,Moderate; severe damage loss if deflected into combo  
Falling Sprint Hit,No-KB Crit,Grounded No-KB user absorbs vector and out-trades airborne hit,Low-Moderate; loses to grounded crit chains  
No-KB Crit,W-Release Crit / Double Crit,Standard and peak crits land faster due to elevated hitboxes,Moderate; vulnerable to double-crit timing  
Double Crit,W-Release Crit / Sprint Deflect,Peak timing requires setup delay; standard crits land faster,High; severe damage penalty if mispredicted

##### 5.2 HP-State Decision Trees: Advantage vs. Disadvantage Protocols

Strategic execution shifts dynamically based on current HP reserves relative to the opponent:

###### *HP Advantage Protocols*

When holding a higher HP threshold than the opponent:

1. **Ground Stability:**  Maintain ground positioning. Avoid initiating aggressive jumping crits, which introduce risks of being baited, deflected, or counter-comboed.  
2. **Sprint-Hit Priming:**  Lead primarily with grounded sprint hits to enforce spatial control and force low-risk trades.  
3. **Synchronous Jump Matching (The QZ Protocol):**  When an opponent jumps to attempt a critical hit, match their jump synchronously while leading with sprint hits. Synchronous jumping negates the opponent's vertical crit advantage while maintaining hit-trade safety.

###### *HP Disadvantage Protocols*

When operating at a lower HP threshold than the opponent:

1. **Distance Maximization:**  Expand neutral distance to deny close-range grounded sprint-hit chains.  
2. **Asynchronous Engagement:**  Refuse symmetrical sprint-hit exchanges, which guarantee defeat under HP deficits.  
3. **High-Reward Mixups:**  Deploy long-range falling sprint hits (leveraging momentum reach to outreach receding targets), 3-block range baits, low-risk crouch dodges, and high-knockback falling sprint hits to disrupt opponent combo states and force neutral resets.

Technical mastery of the 1.21+ combat engine relies on dynamically switching between attack cadences, movement velocity vectors, and hurtbox states in direct response to opponent adaptation.  
