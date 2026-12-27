; ISCC /DVersion=1.0.7 /DApp=folder /DCpu=x64|arm64 /DName=file-name /O<out> 1-wave.iss
[Setup]
AppId={{B5E0B6E4-7C1D-4F43-9A35-5D0C6E1B91A7}
AppName=1-wave
AppVersion={#Version}
AppVerName=1-wave {#Version}
AppPublisher=xskysharma
AppPublisherURL=https://github.com/xskysharma/1-wave
VersionInfoVersion={#Version}
DefaultDirName={autopf}\1-wave
DisableProgramGroupPage=yes
DisableDirPage=auto
; No administrator needed: it installs for the person who runs it.
PrivilegesRequired=lowest
MinVersion=10.0.17763
#if Cpu == "arm64"
ArchitecturesAllowed=arm64
ArchitecturesInstallIn64BitMode=arm64
#else
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
#endif
UninstallDisplayIcon={app}\1-wave.exe
UninstallDisplayName=1-wave
SetupIconFile=..\desktop\icons\1-wave.ico
WizardStyle=modern
Compression=lzma2/ultra64
SolidCompression=yes
CloseApplications=force
OutputBaseFilename={#Name}
LicenseFile=..\LICENSE

[Tasks]
Name: desktopicon; Description: "Put 1-wave on the desktop"

[InstallDelete]
; libraries of an older version must not stay beside the new ones
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"

[Files]
Source: "{#App}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs

[Icons]
Name: "{autoprograms}\1-wave"; Filename: "{app}\1-wave.exe"; AppUserModelID: "xskysharma.1wave"
Name: "{autodesktop}\1-wave"; Filename: "{app}\1-wave.exe"; AppUserModelID: "xskysharma.1wave"; Tasks: desktopicon

[Run]
Filename: "{app}\1-wave.exe"; Description: "Open 1-wave"; Flags: nowait postinstall skipifsilent
; an update from inside the app opens it again
Filename: "{app}\1-wave.exe"; Flags: nowait; Check: Relaunch

[Code]
function Relaunch: Boolean;
begin
  Result := ExpandConstant('{param:RELAUNCH|0}') = '1';
end;
