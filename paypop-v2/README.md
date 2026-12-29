# PayPop (Fabric, Minecraft 1.21.11)
## Build the jar
- No install: upload this folder to a GitHub repo (keep the .github folder), open Actions, download "paypop-jar".
- On your PC: install JDK 21 and Gradle 9.2, run `gradle build`; the jar is in build/libs.
## Install
Put the jar and Fabric API in your mods folder (Fabric Loader 0.20.1 or newer).
## Test
/paytest <amount> (press Tab for the list), or /paytest all
## If real payments do nothing
Edit config/paypop-v2.txt (one regex per line, {amount} for the money, {name} for the payer), then restart. Example:
`^Payment: {amount} from {name}`
