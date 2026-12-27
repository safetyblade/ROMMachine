# CUSTOM-06 Android catalogue

The signed application ships compiled resources only. The reviewed inputs and activation-inventory.json live here. Keep published IDs and the ordered Quick editions permanent. This inventory includes None for surfaces and finishes, the original three section styles and every legacy CARTY token.

## Preparing a reviewed change

1. Review the recipe and SVG changes together. Update the inventory, counts and add matching component or preset records. Keep identifiers unique by category. artwork.lock.json binds the complex source images and their installed files.
2. From the repository root, use Inkscape and Pillow with `python3 design/custom-06/raster.py --write` when changing scenes, backgrounds or banner masters. The lossless assets are self-contained and installed in drawable-nodpi. Review the lock diff and compare the new output to the source. Do not rasterise colour-dependent CARTY vectors.
3. With jsonschema installed, run `python3 design/custom-shelf-02/catalogue.py --write`, then the repository ktlint formatter. This also runs activate.py, updating the native recipe tables, CARTY enum additions, vector layers and current targets. The generator accepts the reviewed subset of SVG geometry. Extend the adapter explicitly before adding new primitives or transforms.
4. Verify both Python commands without --write. The compiler compares generated Kotlin tokens independently of indentation and formatter commas. CI verifies SHA-256 for each source and packaged raster, without depending on a runner-specific Inkscape version. Run ProductionCatalogueTest, DesignPackageTest, CustomisationStudioVerificationTest, MiniatureCartComponentsTest, ShelfOrganisationTest and CartridgeExperienceTest. Review the Android output under build/reports/product-screens and build/reports/cartridge-setup.

## Portable references

Design v1 continues to store cosmetic data only. Optional handheldStyle and cartridgeStyle reference reviewed modular IDs. pad-prefixed and cart-prefixed colours override their own surfaces. A section style's optional art field is a built-in ID. No filenames or local grants are needed to resolve the built-in artwork. Imported designs remain unapplied until chosen. The original v1 defaults still work. Earlier apps cannot resolve new IDs and should be upgraded before opening these files.

Chassis-edge lights use the existing side rails, and shelf-edge uses the Shelf rail. Ambient uses the room background and cartridge-edge follows the face outline. All four are static choices and respect high contrast. Selecting a complete CUSTOM-06 collection preserves the player's current lighting and profile. Select lighting separately in Creator. Use Manage Shelf to choose section artwork individually.

## Setup

Full Setup in the large preview and the direct long-press shortcut use the same setup host. Game records supply the displayed name and platform. There are no structured region or revision fields on the Game entity. The header deliberately avoids inferring them from a filename. Existing capability checks and management dispatch own all game actions. The full-width dialog uses a scrollable index or a two-pane presentation sized from the available width, height and text scale.
