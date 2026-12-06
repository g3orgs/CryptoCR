# CryptoQR Android design draft

[Deutsch](DESIGN-ANDROID-ENTWURF.md) · **English**

The mockup was approved and the home screen and separate workflows were implemented on Android. At the time of this draft, version 0.4.0 provided a CQR2 test workflow. Dark mode, dynamic colors and a security review were planned for later.

## Design basis

The draft follows Material Design 3 for Android. It uses a clear typographic hierarchy, tonal surfaces, light and dark appearances, and dynamic colors from Android 12 with a fixed fallback palette. Surfaces extend to the system bars while text and buttons stay within safe insets. Interactive elements have a touch target of at least 48 dp. [Material Design 3](https://developer.android.com/develop/ui/compose/designsystems/material3) · [Edge-to-edge layout](https://developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge) · [Accessibility](https://developer.android.com/design/ui/mobile/guides/foundations/accessibility)

## Navigation and content

```text
Home
├─ Encrypt → Choose file → Page count → Master password → Printable PDF
└─ Decrypt → Camera or PDF/images → Completeness check → Master password → Original text/file
```

- The home screen offers two equally prominent, clearly labeled actions. Technical settings belong in the individual workflows.
- **Encrypt** opens a screen with a back arrow and title. Choosing a file immediately shows a prominent page count. Print density and redundancy settings then become available.
- **Decrypt** opens a screen with a back arrow and title. Camera scanning and file import are equally easy to reach. The app shows “x of y codes” and asks for the password once the completeness check succeeds.
- Place diagnostics and errors in the relevant workflow. Distinguish the demo from production use. Give the unencrypted demo a visual treatment that makes its status clear.

## Visual guidelines

| Element | Draft |
| --- | --- |
| Background | Warm near-white gray `#F8F7FD`, with `#101117` in dark mode |
| Primary | Muted violet `#5A4AA8`, with lighter `#C8B9FF` in dark mode |
| Encrypt | Tonal violet surface `#EAE4FA` |
| Decrypt | Tonal green surface `#E2F2EC` |
| Text | Dark `#211E29` for primary text, `#676473` for secondary text, with corresponding light colors in dark mode |
| Shapes | Corner radii around 28 dp for large actions and 18 dp for buttons |
| Spacing | 20–24 dp side margins, with 12–16 dp between related elements |
| Typography | Large, distinct heading, 14–16 sp body text and at least 12 sp for supporting information. Respect system font scaling. |

These colors form the fallback palette for devices without dynamic colors. The final Android interface should use Material 3 color roles so components share the same definitions. Check the proposed shapes and spacing on a device with larger fonts and in landscape orientation.

## Wording and interaction

- Use **Encrypt** and **Decrypt** consistently for action titles.
- Describe the result of each action in everyday language on the home screen, for example “Turn a text file into protected QR pages” and “Scan QR codes or open a file”.
- Give the number of printed pages priority immediately after file selection, as previously agreed.
- Avoid blanket claims such as “absolutely secure”. Document the cryptographic details and format version in the exported archive and in the documentation.
- Use text or another non-color cue for progress, errors and successful recovery.

## Implementation at the time of the draft

The former single-screen interface had been split into a home screen and two separate workflows. The existing demo remained visibly labeled as an **unencrypted test** pending the full CQR1 implementation.
