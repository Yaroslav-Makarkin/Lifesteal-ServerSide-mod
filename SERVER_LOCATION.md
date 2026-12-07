# Server Location Documentation

## LifeSteal Mod Server (Just-SMP)

The actual server instance used for testing and deployment is managed by **FreesmLauncher** and located at:

```
%APPDATA%\FreesmLauncher\servers\Just-SMP
```

**Full path on this machine:**
```
C:\Users\jaros\AppData\Roaming\FreesmLauncher\servers\Just-SMP
```

## Important Folders

| Folder | Purpose |
|--------|---------|
| `mods/` | Fabric mods including `lifesteal-1.0-SNAPSHOT.jar` |
| `world/` | Server world data |
| `config/` | Server configuration files |
| `logs/` | Server logs |
| `server.properties` | Server properties (port, motd, etc.) |

## Mod Installation

To install/update the LifeSteal mod on the server:

```powershell
# Build the mod
cd C:\Users\jaros\Desktop\LifeSteal
.\gradlew.bat build

# Copy to FreesmLauncher server mods folder
copy build\libs\lifesteal-1.0-SNAPSHOT.jar %APPDATA%\FreesmLauncher\servers\Just-SMP\mods\
```

**Note:** The `run/` folder in the project root (`C:\Users\jaros\Desktop\LifeSteal\run\`) is the **Gradle/Loom development test environment**, not the actual FreesmLauncher server. The FreesmLauncher server at `%APPDATA%\FreesmLauncher\servers\Just-SMP\` is the one used for actual gameplay testing.

## Server Details

- **Server name:** Just-SMP
- **Minecraft version:** 26.3 (1.21.4)
- **Loader:** Fabric 0.165.0+26.3
- **Mod:** lifesteal-1.0-SNAPSHOT.jar (LifeSteal SMP with Ghost Mode weekly event)