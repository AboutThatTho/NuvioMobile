# Before a release: look at the app

CI checks sizes, edges and saved pictures of the pages it can draw. It can't see the running app, so look at it: about half an hour.

**On:** a TV, a phone upright and sideways, a tablet upright and sideways (the phone emulator with `wm size 1600x2560; wm density 320`; put it back after).

1. **Every main page opens** and nothing is cut off, covered or empty that shouldn't be: Home, Search, Library, Discover, Live TV (guide and list), Sports,
   Calendar, On Demand, Recordings, Downloads, nuTube, Music, Apps, Settings.
2. **Home** in Modern, Classic and Grid. Scroll down and back. Open a title, its episodes, its sources.
3. **TV, remote only:** on each page go down, right, left and Back. One thing is highlighted, always in view, and Back returns to where you were. Open the menu with Left.
4. **Phone and tablet, finger only:** tap the smallest buttons; scroll under the clock; open More; turn it sideways and back on the same page. Tap an empty part
   of the side menu: nothing behind it opens.
5. **Players:** a movie, a channel, a nuTube video and a song. Open every panel. The small window on a phone.
6. **Menus:** hold a poster, a channel, a video and a song. Same look, same wording, first line highlighted on a TV.
7. **Settings:** each section to its end. Search for a setting and open it.
8. **Themes:** Classic, Glass and Material on Home, a menu and a dialog. AMOLED on.
9. **Text at 1.3** on the phone; then **German** and **Arabic** on Home, Live TV and Settings.
10. **Nothing to show:** an empty Library list, a search without results, and aeroplane mode.

**Only a real device shows** how the remote feels, reaching with one hand, a TV that crops its picture, smoothness, and playback (HDR, surround sound, frame rate).

Found something? Fix it, and add the check that would have caught it (`docs/THEME.md`, "Checks on five screens").
