# Splash screen creation guide

The Eclipse IDE and SDK periodically update their splash screens and _About_ dialog branding images.
A new design is typically introduced with the June release and used for four consecutive quarterly releases.

The Eclipse community is invited to propose designs and participate in their selection.

## Requirements

### Splash screen

- **Size:** 452 × 302 pixels
- **Working format:** Prefer an XCF (GIMP) file with separate, editable text layers for the release date and any release name.
  Include or identify any fonts needed to edit it.
- **Files:** Provide a PNG for each of the four releases using the design:
  - `20XY-06`
  - `20XY-09`
  - `20XY-12`
  - `20(XY+1)-03`, for example, `2028-03` after `2027-12`.
- The logo text should say `Eclipse` or `Eclipse IDE` and nothing else.
  The release date and any release name may appear separately.
- The design should be suitable for a professional product.
  It may reflect the Eclipse theme, but this is not required.
- Leave sufficient space in the lower area for the startup message, build ID, and progress bar.
  Ensure that the configured text remains legible against the background; propose configuration changes if necessary.

Previous splash screens:
https://github.com/eclipse-platform/eclipse.platform/commits/master/platform/org.eclipse.platform/splash.png

### About dialog branding image

- Use an excerpt or adaptation of the splash screen that remains recognizable at its displayed size.
- **Sizes:** `116 × 302 pixels` for the default image and `232 × 604 pixels` for the high-DPI image.
- **Format:** PNG.
- Eclipse IDE logo references are available on the [Eclipse artwork page](https://www.eclipse.org/org/artwork/#eclipse-ide-logos).
Follow the [trademark policy](https://www.eclipse.org/legal/logo-guidelines/); modifications to Eclipse logos require prior written permission.

Previous About images:
https://github.com/eclipse-platform/eclipse.platform/commits/master/platform/org.eclipse.platform/eclipse_lg.png

### Rights and submission

Submitters must have the rights and permissions needed to contribute the artwork, including any fonts, third-party imagery, and other incorporated assets, under the project’s contribution and licensing requirements.
Identify those assets and their licenses.
Resolve trademark and licensing questions before voting.

A proposal must include all required images in their intended final appearance and be ready for submission as a pull request before voting begins.
To be considered, a proposal must be announced in the tracking issue by commenting the link to the corresponding pull request.
A _draft_ pull request can be used to gather (early) feedback and a proposal may be altered at the authors discretion until the vote starts.
Contributors are encouraged to share their proposals early, even if it's initially just a draft and not yet completely ready.

## Selection process

The splash screen and branding image are selected from multiple proposals by a public community vote.

Proposals from community members are welcome and actively encouraged.

To be considered for the vote, a community proposal must meet the following requirements before voting starts:
- All required splash screen and branding image files must be available in their final form and ready for submission as a pull request.
  - Follow the [description of the _futureSplashScreens_ staging area](https://github.com/eclipse-platform/eclipse.platform/blob/master/platform/org.eclipse.platform/futureSplashScreens/ReadMe.md) for file path details:
    Name the splash screen files `splash_YYYY-MM.png` for each release and the the About images `eclipse_lg.png` and `eclipse_lg@2x.png`.
- The resulting splash screen and About image must meet the requirements listed above, including readability and high-DPI rendering.

This ensures the winning proposal can be incorporated without delay.
Pull requests for proposals can also be used to gather early feedback.

If too few suitable proposals are received, the Eclipse Foundation marketing team can be asked to provide additional proposals.

Proposals not selected in previous years may be resubmitted if they still meet the requirements and the contributor has the necessary rights.

The vote should have no more than five options.
If more proposals qualify, prefer proposals from distinct contributors and with varied designs to ensure diversity.

The vote should preferably be held as a poll in a GitHub Discussion.
Formally the vote is non binding and committers make the final decision, as usual.
Unless there are significant reasons speaking against it, the community vote should be respected.

Merge the winning proposal’s assets into the staging directory before preparation of the first development cycle that will use them.

## Timeline

- **December of the preceding year, after the December release:**
  - Create a tracking issue in this repository.
  - Announce the call for proposals on the mailing list, referencing the tracking issue, and promote it through suitable channels (e.g., social media).
- **Mid-January:**
  - Send a reminder about the call for proposals.
- **Beginning of February:**
  - Close submissions, check eligibility, publish the shortlist, and start the vote.
    - Announce the vote on the mailing list and promote it through suitable channels (e.g., social media).
    - The vote should be open for aboute two weeks.
- **Two days before end of vote:**
  - Send a voting reminder before the deadline.
- **Mid- to late February:**
  - Close the vote and announce the winner
  - Merge the staged PR of the winning proposal, allowing sufficient review and release-preparation buffer.

Check the actual release schedule each year rather than assuming a fixed March date.