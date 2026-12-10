## 1.0.5 (Beta): linked ships travel together, breathable bases, oxygen extractor

### Important when updating
- The **Oxygen Detector** is now the **Oxygen Distributor**, and its internal id changed from `oxygen_detector` to `oxygen_distributor`. Detectors placed with 1.0.4.x will disappear: pick them up and craft the new block.
- The new Mars and Ignis rocks only generate in chunks you have not explored yet.

### New: linked ships travel together
- Ships that are joined together now travel as one group when they change dimension, both with the Space Transporter and with the Warp Drive. Nothing gets left behind and nothing falls apart on arrival. Supported connections:
  - Springs, ropes, docking connectors and other Create: Simulated / Aeronautics joints.
  - Redstone magnets (Create: Simulated) that are holding two ships together.
  - Gadgets & Gizmos joints, Absolute Kinematics joints and Aeronautics Utility Objects (Transmission Linkage) parts.
- Vehicles and physics blocks resting on top of a ship, or inside it, now travel with that ship. You can park a rover or a smaller ship on a bigger one and carry it to another planet.
- Let It Walk legs (without a Walker Core) now keep all their segments and joints when the ship changes dimension, instead of breaking apart at every joint.
- Works in every direction: leaving a planet, going down to one, and jumping between planets and solar systems.
- Kinetic blocks (shafts, gearboxes, windmills, bearings, machines) keep working after a ship crosses dimensions. The rotation source of linked blocks (Simulated's rotating bearing) and "extra kinetics" now move with the ship.

### New: oxygen for fixed bases
- **Oxygen Distributor** (replaces the Oxygen Detector): gives air to a fixed base. It scans the room around it (up to 4096 blocks) and, if the room is sealed, you can breathe inside and you are protected from storms.
  - 4000 mB tank. It uses 2 mB/s plus 1 mB/s for every 100 blocks of air. No redstone needed.
  - Outputs a redstone signal when the room has air, and a comparator signal with the tank level.
  - Open doors, trapdoors and fence gates count as gaps; glass, panes and slabs count as walls.
  - New 3D model with a glass tank that **shows the oxygen level**.
- Create Deep Seas **Diffuser** and **Creative Oxygenator** now also work in sealed areas made of normal world blocks, not only on ships.
- On arriving at Cerulea, ships with oxygen compartments get a 90 second grace period, so animals do not drown while the air is recalculated.

### New: oxylite and the Oxygen Extractor (for planets without water)
- New ores `oxylite_ore` and `dark_oxylite_ore` in Ignis, Venus, Frozen World, Titan, Mars, Velo, Fulgor, Ferra and the Moon. They drop raw oxylite (Fortune and Silk Touch work).
- **Oxygen Extractor:** a Create machine (4 SU per RPM per block, minimum 16 RPM) that turns oxylite into 1000 mB of oxygen or water.
  - Menu with 3 slots per block (oxylite only) and a button to switch between oxygen and water.
  - **Connects like Create fluid tanks**, up to 3x3x3. Connected extractors share their slots, tank and consumption and work as one bigger machine (every spinning block adds one oxylite per batch). A pipe or hopper on any block pulls from the shared tank.
  - Rotation can come in through **any face**, and if one block receives rotation the whole group spins.
  - The 3D model stretches when blocks connect (window, panel, porthole and details join up), with no flickering.
  - A **window shows the fluid level** (oxygen or water) of the whole group.
  - When a Create shaft connects, a small **collar** appears on that face.

### New: suits
- The chestplate now has **two tanks**: lava (for flying) and oxygen (for breathing). You can refill the oxygen with a bucket. Chestplates taken from the creative tab come full.
- The chestplate icon shows **two bars**: orange for lava and light blue for oxygen, so you can see your levels in the inventory and hotbar without hovering. They replace Cosmonautics' orange bar, which was actually measuring oxygen.
- Inside a room with air the suit no longer uses oxygen or shows the air timer.

### New: tooltips
Machines now tell you **what they do and what they need** in the tooltip: gravity generator, inertial dampener and its parts, warp drive, navigation console, space transporter, time freezer, methane engine mount, oxygen distributor, oxygen extractor and the oxylite ores. Adding a description for a new item only takes its language keys.

### New: worlds and textures
- New **planet textures** (13): Amber, Aurelia, Saturn, Titan, Venus, Mars, Ferra, Fulgor, Frozen World, Ignis, Thalassa, Velo and the Moon. Banded planets (Aurelia, Saturn, Venus, Titan) use an atlas with polar caps.
- New style for **ores** (37 of them, plus oxylite), painted on each planet's own stone.
- **Mars and Ignis rocks:** `martian_rock` and `ignis_rock` (with bricks, polished, stairs and slabs) and `ignis_crust` (light level 8). Mars and Ignis now use them in their terrain.

### Fixes
- When a group of linked ships went down to a planet, the pieces ended up mirrored or on the wrong side of the main ship (still connected, but outside it). The whole group now rotates together, so every piece keeps its place.
- Spinning blocks no longer stop working after traveling between dimensions (elbows, windmills, bearings, machines kept spinning but did nothing).
- Air bubbles flickering inside a room with air; losing air when standing against a closed door; the client no longer predicts air loss on its own, the server tells it.
- The Oxygen Distributor no longer lets you see through the block.
- Extractor flickering where faces touched; error when putting oxylite into the extractor menu.
- Odd pattern on the polished Ignis rock edge when placing blocks together.
- **Animals in a physics base dying when you walk away:** Sable was applying wall-collision damage (`flyIntoWall`) to creatures with the player far away. That damage is now ignored for creatures when no player is within 64 blocks. Storm wind also no longer accelerates entities that are not being updated and its speed is capped.
- Suit armor: the body parts under the armor (hair, sleeves, jacket, pants layers) no longer poke through or flicker, and the first person hand no longer disappears.

### Known issues
- We have not found what exactly made animals in a physics base take that collision damage. The protection above is in place; if you see animals die, the log has `[Muertes]` lines with the cause, speed and position.
