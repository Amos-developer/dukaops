# DukaOps Stock Cube - production identity

Selected direction: concept 03, Stock Cube. The three inventory planes create a D through the negative space. The production refinement uses consistent gutters, softened outer corners and a bold outlined wordmark.

## Palette

- Navy: `#0D2D4A`
- Teal: `#00A69C`
- White: `#FFFFFF`, used in the inverse variant.

The application's theme colors are preserved. The SVG assets use these exact solid fills, with transparent counters and backgrounds. Wordmark letters are vector outlines, so no external font is required at runtime.

## Production assets

Assets are in `dukaops-frontend/public/brand/`:

- `dukaops-logo.svg`: full navy/teal lockup for light backgrounds.
- `dukaops-logo-inverse.svg`: white/teal lockup for navy backgrounds.
- `dukaops-mark.svg`: compact navy/teal cube.
- `dukaops-mark-inverse.svg`: compact white/teal cube.
- `favicon.svg`: cube on a navy browser-icon tile.
- `favicon-32.png`: 32-pixel browser fallback.
- `apple-touch-icon.png`: 180-pixel touch icon.

The shared `BrandLogo.jsx` component selects the full or compact asset and the appropriate background variant. It is used in public navigation, the footer, the app sidebar, the workspace header, login, registration and password recovery. The sidebar switches to the compact mark when collapsed.

The full lockup uses a 414 x 120 viewBox; the symbol uses 112 x 120. Keep the proportions and clear space. Use the full lockup at 36-42 pixels high and the symbol at 30-32 pixels in app chrome. Use the inverse variant on dark backgrounds.

## Review files

- `reference.png`: visual refinement produced with the built-in image-generation tool from the selected concept.
- `production-preview.png`: preview of the production vector geometry and outlined lettering, including small-size marks.
- `REFINEMENT-PROMPT.md`: the image-generation prompt.

The SVG artwork is the editable production source. It does not embed the concept presentation image, a font file, raster textures or gradients.
