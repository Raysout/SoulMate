# SoulMate Animation Studio (Clean-Room v2)

Self-contained browser tool (zero dependencies, no `npm` or build step required) for authoring, validating, and previewing SoulMate 4-layer JSON animation clips.

## Usage
1. Open `tools/anim_studio/index.html` directly in any modern browser.
2. Drag the 3D viewport to orbit the 64×64 companion rig (toggle **Wide/Slim**, **Armor**, and **Female Chest** layers).
3. Scrub the timeline, select bones (`head`, `body`, `right_arm`, `left_arm`, `right_leg`, `left_leg`), and adjust rotations/positions.
4. Click **`lockUpperBodyY`** to synchronize vertical `pos.y` across `head + body + right_arm + left_arm` so armor and sleeves never detach.
5. Verify the green **PoseBuffer Validator** banner, then click **Export JSON** or **Download .json** and place the file into:
   `src/main/resources/assets/soulmate/soulmate/animations/<clip_name>.json`
   (or any client resource pack under `assets/<namespace>/soulmate/animations/`).
