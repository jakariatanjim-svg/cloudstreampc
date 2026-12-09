; Builds the portable install package.
;
; The user picks the drive, the app keeps everything it writes inside
; <install folder>\data, and the uninstaller asks whether that folder should
; survive. Silent runs are used by the in-app updater:
;   cloudstreampc-X.Y-portable-setup.exe /VERYSILENT /SUPPRESSMSGBOXES /NORESTART
;      /DIR="<same folder>" /update=1

#define MyAppName "CloudStream"
#define MyAppExeName "CloudStream.exe"

#ifndef MyAppVersion
  #define MyAppVersion "1.0"
#endif

#ifndef AppImageDir
  #define AppImageDir "..\build\compose\binaries\main\app\CloudStream"
#endif

[Setup]
AppId={{5F3B1E4A-8C62-4D71-9F0B-2A6D18C7E930}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppVerName={#MyAppName} {#MyAppVersion}
AppPublisher=cloudstreampc
AppPublisherURL=https://github.com/jakariatanjim-svg/cloudstreampc
AppSupportURL=https://github.com/jakariatanjim-svg/cloudstreampc/issues
DefaultDirName={sd}\{#MyAppName}
DisableDirPage=no
DefaultGroupName={#MyAppName}
DisableProgramGroupPage=yes
LicenseFile=..\..\LICENSE
OutputDir=..\build\installer
OutputBaseFilename=cloudstreampc-{#MyAppVersion}-portable-setup
SetupIconFile=..\src\desktop-icons\icon-windows.ico
UninstallDisplayIcon={app}\{#MyAppExeName}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
PrivilegesRequired=admin
PrivilegesRequiredOverridesAllowed=dialog
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=yes
RestartApplications=no

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[Files]
Source: "{#AppImageDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[InstallDelete]
; A new app image replaces the old one completely, otherwise jars from the
; previous version would stay behind and get loaded twice.
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
Type: filesandordirs; Name: "{app}\bin"

[Dirs]
; data is the only folder the app writes to. Normal users get write access here
; so the app still works when it is installed under Program Files.
Name: "{app}\data"; Permissions: users-modify
Name: "{app}\data\temp"; Permissions: users-modify
Name: "{app}\data\cache"; Permissions: users-modify
Name: "{app}\data\logs"; Permissions: users-modify
Name: "{app}\data\downloads"; Permissions: users-modify

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "Launch {#MyAppName}"; Flags: nowait postinstall skipifsilent
; The updater starts the installer, so a silent run has to bring the app back up.
Filename: "{app}\{#MyAppExeName}"; Flags: nowait runasoriginaluser; Check: IsSilentUpdate

[UninstallDelete]
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
Type: filesandordirs; Name: "{app}\bin"
Type: files; Name: "{app}\{#MyAppExeName}"

[Code]
var
  KeepData: Boolean;

function IsSilentUpdate(): Boolean;
begin
  Result := (ExpandConstant('{param:update|0}') = '1') and WizardSilent;
end;

function InitializeUninstall(): Boolean;
begin
  Result := True;
  // Nobody is there to answer a prompt during a silent uninstall, so the data stays.
  if UninstallSilent then
    KeepData := True
  else
    KeepData := MsgBox('Keep your settings, watch history and downloads?' + #13#10 +
      'Answer No to delete the data folder as well.', mbConfirmation, MB_YESNO) = IDYES;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  if CurUninstallStep = usPostUninstall then
    if not KeepData then
      DelTree(ExpandConstant('{app}\data'), True, True, True);
end;
