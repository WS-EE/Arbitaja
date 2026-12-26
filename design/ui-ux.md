# Arbitaja UI/UX proposal

Replace the current frontend with three workspaces and a shared **Presentation** display. A competitor can see why their rank changed. A judge can find the next unmarked step. An admin can trace a result from the marking scheme to publication.

## Layout and navigation

Keep the original Arbitaja logo. Put **Switch competition**, the theme control and the account menu in the header. Selecting another competition changes the view. Its schedule controls when scoring starts.

Keep the competition, day, time remaining and score visibility in view. Highlight the current page in a collapsible sidebar. On small screens, open the same navigation from a menu button. Judges and admins can check the public board and return to the same competitor, step and filters.

Use white surfaces on soft grey, dark text, fine dividers and blue for selections and primary actions. Keep the same hierarchy in dark mode. Align numbers in tables, label chart lines directly and pair status colours with text or icons. Make long lists searchable and all controls keyboard accessible. Show the last update time and preserve focus during refreshes.

## Competitor

### Getting started

**Sign up** asks for school, competition and either Competitor or Expert. Show the request as pending until an admin reviews it. An Expert is a trainer with read-only access to the assigned competitor from the same school for that event. School membership alone grants no access.

**Account settings** covers profile, password, assigned roles, personal API keys and sign-out. The competition switcher shows upcoming, live, frozen and published events.

### Live board and progression

Lead with the competitor’s total, position, recent points and remaining time. Show each day’s score alongside its maximum. Place the trend chart beside the nearest rivals and show the gap to the next position. From **What changed**, the competitor can compare scores at the moment their rank changed. Following someone else’s public performance keeps **My review** tied to the signed-in competitor.

**Progression** shows one smooth cumulative score chart for the field. Highlight a competitor, change the time range and read exact totals. Show the closest pair, biggest recent gain and lead changes.

### Compare and simulate

**Compare** shows how the gap changed and the difference in points for each occupational skill where permitted. Keep highlights inside replay with a clear return to live scores. **What if?** lets a competitor try a change in points privately. Label the simulation throughout and keep the official score visible.

### My review and Agent results

**My review** compares personal totals and daily scores with the anonymous field average. Show one task per row with its maximum. The step breakdown separates partial credit, missed points and pending marks. A pending mark is distinct from a recorded zero.

Only after an admin [releases the reports](#from-the-last-check-to-publication) does **Agent results** appear directly below **My review**. Open a test from either view to see expected and actual output, timing, outcome and final points.

During a freeze, label the last visible update. After publication, the board becomes **Results** with final totals, approved medals and the score breakdown each viewer may see.

## Judge

Admins create Judge and Admin accounts directly. **Sign in** opens the workspace for the selected competition and the account’s permissions. The same screen offers sign-up and guest access to Presentation. Organisers retain access to their own competitions. That role alone grants neither scoring rights nor global administration.

### Marking a step

The **Scorecard** keeps the competitor, overall score and daily totals visible. Search by task or step and filter pending marks, even with a hundred tests. Give each step its own maximum and allow fractional points.

Preview the day and overall totals before choosing **Save** or **Save & next**. **Score history** shows the marks that count alongside the previous value, replacement, reason, author and time. Keep authorised deletion and restoration available with their history intact.

### Diagnosing a check

When a station reports an error, **Checks** shows whether the test ran, the expected and actual output, and which mark still counts. A judge’s mark on an automated step takes priority while a hold is active. Preview the effect of releasing the hold before confirming.

## Admin

Separate **Management**, where staff configure the competition, from **Workspace**, where they run it.

### Event setup

Set the schedule, daily point limits, roster and public names. Define the competition’s occupational standard (WSOS). Each scoring step has a task, day, skill, maximum and scoring method. Flag missing links and totals that do not reconcile. Different competitions can use different skills and task codes.

**Checks & scripts** shows the linked step, command, target, assigned Agent, timeout, expected output and run history. The judge later sees the result under [Checks](#diagnosing-a-check). Support JSON and Excel import and export for both scoring steps and checks. Preview changes and errors before import. Keep Agent registration, defaults and station assignments available to authorised staff. Flag checks with no available Agent.

### Accounts and access

Manage users, schools, registration requests and trainer assignments. Show who can act in each competition, which roles grant their permissions and where separation of duties applies. A competitor cannot judge their own competition. Retain controls for API keys.

### Live operations

**Overview** separates scoring completeness from points earned. Select a cell to see the individual steps. **Agents & checks** shows every station’s last contact, delayed reports and recent anomalies. Inspect the actual output behind a connection error alongside the retained mark.

**API calls** shows request volume, status codes, latency and errors by endpoint over 15 minutes or 1, 4, 8, 24, 48 or 72 hours. Keep HTTP activity distinct from test outcomes.

**Freeze preview** compares public and staff totals for each day. Judges keep scoring. Earlier frozen marks stay hidden on later days until publication. Apply the same cutoff to totals, charts, comparisons, replay and Presentation.

**System** covers built-in Agent settings and the audit log. Preserve the existing archive, deletion and restoration controls.

### From the last check to publication

During scoring, a valid pass or failure can update an eligible mark. A missing reply or connection error keeps the last confirmed result and points. Show the communication issue separately.

At the scheduled end, **Closing review** preserves a snapshot of every mark. Queue late Agent reports for manual review if they would change a status or score in either direction. A daily freeze does not trigger this rule. Show the start and arrival times and the effect on the total. An authorised reviewer can keep the closing mark or accept a change with a recorded reason.

Compare all closing and reviewed marks. Publishing scores locks the official marks. Keep Agent closure, score publication and medal approval distinct. Approving shared medals leaves point totals unchanged.

After the event and review, preview each report with sensitive output removed. Require a separate manual confirmation to publish Agent results. Only the competitor and their assigned Expert receive the individual report. Commands, credentials and staff notes stay private. Withdrawing access leaves scores intact.

## Presentation

Guests can open **Presentation** only. The full-screen display refreshes automatically and rotates between two views without audience input. Offer white and dark modes, large labels, hidden controls and a clear indication when public scoring is frozen.

**Progression** shows the whole field, cumulative scores, directly labelled totals and time remaining. **Comeback** shows the biggest climb over a 30-minute stretch.
