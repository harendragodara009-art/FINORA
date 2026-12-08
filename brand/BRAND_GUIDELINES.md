# Brand Identity & Usage Guidelines

> **Temporary Configurable Brand Name:** `Aureva`
> The final product name is pending executive approval. All application copy reads from a single central configuration file (`app/src/main/java/com/example/core/config/BrandConfig.kt`) and `res/values/strings.xml` (`app_name`) so the name can be replaced across the entire application in one edit.

## 1. Symbol Concept — The Vault & Ascending Ledger Mark
The geometric emblem combines three deliberate structural motifs:
- **Midnight Navy Foundation (`#101D35`)**: Institutional trust, clarity, and security.
- **Emerald Ascending Facet (`#087F68`)**: Disciplined financial organization, healthy cashflow, and steady growth.
- **Champagne Gold Vault Prism & Keystone (`#C8A96B`)**: Precision accounting, wealth preservation, and balance.

No wallet clipart, bank columns, decorative noise, or soft rainbow gradients are used. Every angle snaps cleanly to an architectural grid so the mark remains unmistakable down to 16px favicon and 48dp Android launcher icon sizes.

## 2. Asset Inventory (`/brand/`)
| Asset | File | Usage |
|---|---|---|
| Primary Logo | `brand/logo-primary.svg` | Default horizontal lockup on white or light surfaces |
| Compact App Icon | `brand/logo-icon.svg` | Square icon for app launchers, navigation rails, splash |
| Monochrome Logo | `brand/logo-monochrome.svg` | Invoices, PDF receipts, legal watermarks, single-ink print |
| Light-Background Variant | `brand/logo-light.svg` | Warm Ivory (`#F7F5EF`) & White surfaces |
| Dark-Background Variant | `brand/logo-dark.svg` | Midnight Navy (`#101D35`) & Deep Navy (`#172944`) surfaces |
| Favicon | `brand/favicon.svg` | Web browser tab icon (32×32 optimized geometry) |
| Android Adaptive Icon | `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` | Android home screen & launcher |

## 3. Color Palette Tokens
- **Midnight Navy**: `#101D35` — Primary ink, dark surfaces, authority headers
- **Deep Navy**: `#172944` — Elevated dark cards, navigation rail, secondary ink
- **Emerald**: `#087F68` — Primary actions, positive cashflow, verified status
- **Champagne Gold**: `#C8A96B` — Premium accent, workspace highlights, active badges
- **Warm Ivory**: `#F7F5EF` — Primary light canvas background
- **Pure White**: `#FFFFFF` — Elevated light cards & input containers

## 4. Clear Space & Minimum Sizes
- Maintain clear space around the emblem equal to at least **25% of the icon height** on all four sides.
- Minimum horizontal lockup width: **120dp / 120px**.
- Minimum standalone icon mark size: **24dp / 24px** (16px for favicon).

## 5. Typography Pairing
- **Display & Headings**: `Plus Jakarta Sans` (SemiBold / Bold, tight tracking)
- **Body & Interface Labels**: `Inter` (Regular / Medium, high readability)
- **Financial Amounts & Ledgers**: `JetBrains Mono` / tabular numerals (`fontFeatureSettings = "tnum"`) so decimal points and columns align vertically.

## 6. How to Rename the Product Later
1. Update `BrandConfig.APP_NAME`, `BrandConfig.TAGLINE`, and `BrandConfig.WORDMARK_UPPER` in `app/src/main/java/com/example/core/config/BrandConfig.kt`.
2. Update `app_name` in `app/src/main/res/values/strings.xml`, `rootProject.name` in `settings.gradle.kts`, and `name` in `metadata.json`.
3. Update the `<text>` element in `brand/logo-*.svg`.
