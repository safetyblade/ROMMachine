# CARTLINK Community Directory — CL-D.03

Run npm test and npm run build:directory from cartlink-sdk. Serve directory/dist over HTTPS (or localhost for development). The directory is built from registry.json, reviewed publisher public keys and signed submissions. Only independently reviewed publishers and releases should be added by maintainers; no real entries are preapproved. Each release is verified before inclusion. Latest version only; revoked latest entries do not fall back to older versions. Revocation supports plugin ID, plugin ID@version, or publisher:ID.

The browser provides search, exact game title and type filters, release information, signature and SHA-256 verification before downloading the original JSON, and local download-history version notices. The catalogue's HTTPS origin and reviewed registry are the trust anchor; this is not an independently signed catalogue. Refresh is manual. Browser support for Ed25519 Web Crypto is required for verified downloads. No automatic installs, remote execution or emulator access.

Import downloaded JSON in CARTLINK using the existing management/approval flow. Android-side signature enforcement, direct directory navigation, installed-device update detection, remote revocation of previously installed packs, public hosting, and actual device/security certification are not implemented by this package. Download history is not proof of installation. Web manifest signatures do not authenticate mutable hosted code.

CI generates the directory artifact; review and deploy that artifact to a controlled HTTPS origin before public use.
