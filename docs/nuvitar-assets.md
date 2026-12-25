# Nuvitar: what the reference character needs that the app doesn't have

Checked on 17 Dec 2026 by reading all 21 character files in `app/src/main/assets/thor_avatar` (10 female, 11 male).

## What the files contain

- One shared 62-joint body skeleton, the same in every file.
- No morph targets (blend shapes) at all, so no blink, grin, laugh, surprise or side-eye.
- No jaw, eye or eyelid joints. Faces are painted on the head mesh, so the face can't move.
- Nine animations each: Idle, Idle_Neutral, Wave, Walk, Run, Roll, Interact, Punch_Right, HitRecieve. There is no sitting or seated idle.
- Clothing is baked per character: tops, bottoms and shoes are separate meshes, but always from the same outfit set. None of the reference pieces exist.

## Needed to match the reference

1. **A face rig** for the head we use (male and female), with these blend shapes: `blink_L`, `blink_R`, `smile` (grin), `laugh` (open mouth), `surprise` (brows up, mouth O), `look_L` / `look_R` (side-eye), plus `brows_up` / `brows_down`. The ARKit 52-shape set covers all of these if an artist prefers to work from a standard.
2. **Eyes as separate meshes** with an eye joint each (or the look shapes above), so the eyes can follow the camera.
3. **A seated rig and animations** for Nuvitar Home: sit down, a seated idle with breathing, and a seated laugh or reaction. It must use the same 62-joint skeleton so it can play on every outfit.
4. **Clothing from the reference**, each as its own mesh skinned to the same skeleton and named by slot (`top_`, `bottom_`, `shoes_`, `hat_`, `hair_`):
   - varsity jacket (cream sleeves, navy body, chenille letter patch), with its own colour slots for body and sleeves
   - fitted cap with a star on the front, worn forward and backward
   - curly medium hair that works with and without the cap
   - short full beard
   - high-top sneakers (white, with a coloured swoosh slot)
   - slim jeans or joggers
5. **The companion cat** (Jax, the grey tabby): a rigged model with a curled sleeping pose, slow breathing and an ear flick. Until it exists the app draws a 2D Jax on the sofa.
6. **Textures** at 1024 × 1024 per outfit piece, with a base colour mask for the tint slots the Studio offers.

## What works without these

- The Studio and Home are built and use the current characters.
- Expression buttons stay hidden until a face rig is present.
- Home shows a close standing portrait on the right instead of a seated pose.
- A drawn Jax, with breathing and an ear flick, appears on the sofa.
- Lighting is a warm key, a cool rim and a soft neutral fill, with a floor contact shadow.
