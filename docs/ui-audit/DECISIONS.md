# UI audit: decisions for the owner

Matters of taste and layout. On Dec 28 the owner chose every recommendation; each entry ends with what was done. Pictures are in `build/ui-audit/` on the audit's computer, not in git.

### D-1 How far a phone's pages sit from the screen's edge
- Now: Live TV 12 dp, Calendar, Sports and Downloads 14, Home and Library 16, Discover 20, Music 23, the Settings list 28.
- Pictures: `phone/home`, `phone/calendar`, `phone/discover`, `phone/music`, `phone/settings`
- Options: (a) leave it; (b) 16 dp on every page but Live TV's guide, which needs the width.
- Recommendation: (b). Going from page to page the first line of text jumps by up to 16 dp.
- **Done**. Live TV's guide keeps 12.

### D-2 A phone's Settings heading moves away in three ways
- Now: on some pages it scrolls away with the list, on some it stays, on some it shrinks.
- Pictures: `phone/s_layout2`, `phone/s_live2`, `phone/s_music2`
- Options: (a) leave it; (b) it always scrolls away; (c) it always stays.
- Recommendation: (c). The Back arrow is in it.
- **Done**: the name of the page you are on is in the bar with the arrow, also on a page inside a page; the line that explains the page scrolls.

### D-3 The page called "Remote & Buttons — Button Mapper"
- Now: the only page with two names in its title.
- Options: (a) leave it; (b) "Remote & Buttons".
- Recommendation: (b).
- **Done**.

### D-4 Guide rows on a phone held sideways
- Now: 46 dp from row to row, 2 under what a finger should have, so that one more channel fits.
- Pictures: `phoneland/livetv`
- Options: (a) leave it; (b) 48 dp.
- Recommendation: (b), if losing about a quarter of a row is fine.
- **Done**.

### D-5 Apps on a wide screen
- Now: the grid stops short of the right edge, wider or narrower with the number of columns.
- Pictures: `tv/apps`, `tabland/b0`
- Options: (a) leave it; (b) stretch the tiles to fill the row.
- Recommendation: (a) on the TV, where the tiles match Home's app row.
- **Left as it is**.

### D-6 Capitals in menus and headings
- Now: setting titles are in Title Case, as decided. Menus and headings are mixed: "Choose a Country", "Show On Demand From", "Find Channels" beside
  "Choose a version", "Pick a day", "Channels for this game", "Live TV display", "Watch now", "Fix the channel".
- Options: (a) leave it; (b) Title Case for menu rows and headings too; (c) sentence case for them.
- Recommendation: (b). Most already are, and they sit beside setting titles.
- **Done**: about 440 menu rows, buttons and headings. Hints and messages keep small letters.

### D-7 The chosen chip over a list of sources
- Now: filled with the accent colour. Every other chosen tab and chip has an accent outline and accent text.
- Pictures: `tv/sources_top`, `phone/sources`
- Options: (a) leave it, as in Nuvio; (b) the app's tab look.
- Recommendation: (b).
- **Done**, in the player and on the page of streams.

### D-8 The chosen row in the movie player's subtitles panel
- Now: filled with the accent colour, with a white ring when highlighted: Nuvio's own look. The app's menus use a tick.
- Pictures: `tv/tvpl_2`
- Options: (a) leave it, as in Nuvio; (b) the menus' tick.
- Recommendation: (a).
- **Left as it is**.

### D-9 Music's big picture on an upright tablet
- Now: it takes more than half of the screen, so only one row shows under it.
- Pictures: `tab/music`
- Options: (a) leave it; (b) at most 45% of the height.
- Recommendation: (b).
- **Done**.

### D-10 Time left, in two styles
- Now: "11m left" on the Live TV player's bar, "12 min left" in the guide.
- Options: (a) leave it; (b) "12 min left" in both.
- Recommendation: (b).
- **Done**.

### D-11 Cast photos that open nothing
- Now: with TMDB off (Settings › Integrations) or not answering, a title's cast come from the add-on without a page of their own. The photos still look and act like buttons, and OK or a tap does nothing. NuvioTV does the same.
- Options: (a) leave it; (b) search for the person's name instead; (c) say "Turn on TMDB to see this person".
- Recommendation: (b).
- **Done**: Search opens with the name typed.

### D-12 Team logos on their own colour
- Now: a game's card is painted in the two teams' colours with their logos on top. A few logos are the same colour as the card, such as Penn State and Duke, and are hard to see (Calendar, Sports, Home).
- Options: (a) leave it; (b) a thin light edge round every logo; (c) a darker or lighter card when the logo is too close to it.
- Recommendation: (b).
- **Done**, on Sports, Home, the Calendar and a game's page.

### D-13 nuTube Subscriptions on a TV: two card sizes
- Now: "Most Relevant" has cards of Home's size. Under it, "Latest" has slightly narrower ones (177 against 187 wide), so that four fit beside the list of channels. The columns don't line up.
- Options: (a) leave it; (b) Home's size in both, which leaves three to a row and an empty strip; (c) the narrower size in both.
- Recommendation: (c), on this page only.
- **Done**.

### D-14 nuTube's plain background
- Now: nuTube's pages are one flat colour. The other pages (Library, Search, Sports, Music, Settings) have the theme's soft shading. nuTube's rows fade out into that flat colour, which was done on purpose to spare slower boxes.
- Options: (a) leave it; (b) the theme's background, with Home's kind of fade on the rows.
- Recommendation: (b), after trying it on a slow box.
- **Done**. **Not tried on a slow box**: there is none here.

### D-15 Teams with the same name
- Now: following Kentucky in two sports shows "Kentucky" twice, in Pick Your Teams and in Settings > Sports, with nothing to tell them apart.
- Options: (a) leave it; (b) the sport in small letters under the name.
- Recommendation: (b).
- **Done**, with the league's name ("Men's College Basketball"): one sport can have a men's and a women's team.

### D-16 Black title logos
- Now: a few titles only have a black logo. On Home's dark shade it can hardly be seen (`tv/ag_gap0`).
- Options: (a) leave it; (b) the title in plain white words when its logo is nearly black; (c) turn such a logo white, which spoils logos in two colours.
- Recommendation: (b).
- **Done**, wherever a title's logo lies on a picture or a dark page. A logo counts as too dark when under 8% of it is lighter than dark grey.
