#!/system/bin/sh
# SPDX-License-Identifier: GPL-2.0-only
# Builds this phone's patched Bluetooth files from its own stock files.
#
# usage: sh generate.sh MODULE_DIR [OLD_MODULE_DIR]
#
# Nothing from Samsung ships in the module: the zip carries a recipe (symbol names and masked
# instruction hashes), a firmware-independent payload and small tools. This script finds the
# addresses in the phone's stock libraries, writes the payloads, then records the hashes of what
# it read and wrote. Any item that cannot be found stops everything and the phone stays stock.
#
# Output: lines for the user go through ui() (prefixed "@@" when AHALLE_UI=1, which customize.sh
# sets so it can show them on the installer screen); everything else is developer log text.
set -eu
MODDIR=${1:?module directory}
OLD=${2:-}
BB=/data/adb/ksu/bin/busybox
G="$MODDIR/generic"

# ---- user-facing text: ko ja zh es fr, English for every other language -----------------------
LANGCODE=$(getprop persist.sys.locale 2>/dev/null || true)
[ -n "$LANGCODE" ] || LANGCODE=$(getprop ro.product.locale 2>/dev/null || true)
case "$LANGCODE" in ko*) LANGCODE=ko;; ja*) LANGCODE=ja;; zh*) LANGCODE=zh;; es*) LANGCODE=es;; fr*) LANGCODE=fr;; *) LANGCODE=en;; esac
ui() { if [ "${AHALLE_UI:-}" = 1 ];then echo "@@$*";else echo "$*";fi; }
# t KEY prints the text of KEY in the chosen language (generated block; edit tools text source).
t() {
 case "$LANGCODE:$1" in
  ko:title) echo 'AHALLE — aptX HD Adaptive LL Lossless Enabler';;
  ko:modver) echo '모듈 버전:';;
  ko:by) echo '제작: EomukP (based on Shizuka by EmilyTsum)';;
  ko:intro) echo '이 기기의 블루투스 파일을 읽어서, 이 기기에 맞는 패치 파일을 생성합니다.';;
  ko:s1) echo '[1/4] 기기 확인';;
  ko:s2) echo '[2/4] 패치 위치 탐색';;
  ko:s3) echo '[3/4] 오디오 패치 파일 생성';;
  ko:s4) echo '[4/4] 블루투스 앱 패치 파일 생성';;
  ko:done) echo '완료';;
  ko:failed) echo '실패';;
  ko:sec) echo '초';;
  ko:model) echo '모델:';;
  ko:firmware) echo '펌웨어:';;
  ko:audio) echo '블루투스 오디오:';;
  ko:unknown) echo '확인 불가';;
  ko:finished) echo '생성이 완료되었습니다.';;
  ko:next) echo '다음 단계';;
  ko:next1) echo ' 1. 기기를 재부팅해 주세요.';;
  ko:next2) echo ' 2. KernelSU의 모듈 목록에서 AHALLE의 "액션"을 눌러 앱을 열고, "활성화"를 눌러 주세요.';;
  ko:next3) echo '    (홈 화면의 AHALLE 아이콘으로도 열 수 있지만, 이 경우 AHALLE에 su 권한을 허용해야 합니다.)';;
  ko:upd) echo '펌웨어 업데이트 후';;
  ko:upd1) echo ' • 업데이트 후 루팅을 다시 하면 AHALLE가 새 파일에 맞게 자동으로';;
  ko:upd2) echo '   생성하고 적용합니다. 다시 설치하지 않아도 됩니다.';;
  ko:upd3) echo ' • 새 펌웨어가 크게 바뀌어 적용할 수 없으면 아무것도 변경하지 않고';;
  ko:upd4) echo '   기본 상태로 유지됩니다. 이 경우 새 펌웨어를 지원하는 AHALLE 버전이 나오면 다시 설치해 주세요.';;
  ko:undo) echo '문제가 생기면 앱에서 "비활성화"를 눌러 기본 상태로 되돌릴 수 있어요.';;
  ko:report) echo '시험해 보셨다면 성공 여부와 관계없이 기기 모델, 펌웨어, 결과를 알려 주세요. (앱의 "보고서 저장" 파일과 install.log 첨부)';;
  ko:n1) echo 'AHALLE는 Snapdragon을 탑재한 삼성 갤럭시 기기를 위해 제작되었습니다.';;
  ko:n2) echo '다른 칩을 탑재한 기기나 타사 기기에서는 동작하지 않을 가능성이 매우 높습니다.';;
  ko:n3) echo '동작을 보장하지 않으며, 사용으로 생기는 문제에 대해 제작자는 책임지지 않습니다.';;
  ko:end) echo '기기는 기본 상태 그대로예요.';;
  ko:details) echo '(상세 기록: /data/adb/ahalle/install.log)';;
  ko:r_noroot) echo '루트 권한이 필요합니다. KernelSU에서 설치해 주세요.';;
  ko:r_nobb) echo 'KernelSU를 찾지 못했습니다. KernelSU 앱에서 설치했는지 확인해 주세요.';;
  ko:r_nogen) echo '모듈 파일이 손상되었습니다. zip을 다시 내려받아 설치해 주세요.';;
  ko:r_nohal) echo '이 기기의 블루투스 오디오 방식을 확인할 수 없어요. 설치를 취소합니다.';;
  ko:r_noapk) echo '블루투스 앱의 위치를 확인할 수 없어요. 설치를 취소합니다.';;
  ko:r_unread) echo '필요한 시스템 파일을 읽을 수 없어요. 설치를 취소합니다.';;
  ko:r_active) echo '이전 버전이 활성화되어 있어서 기본 파일을 읽을 수 없어요. 앱에서 "비활성화"를 누르고 재부팅한 뒤 다시 설치해 주세요.';;
  ko:r_search) echo '패치 위치를 찾는 중 오류가 발생했어요. 설치를 취소합니다.';;
  ko:r_fw) echo '이 기기의 펌웨어는 아직 지원되지 않습니다. 변경된 내용은 없고 기본 상태가 유지돼요. 새 펌웨어를 지원하는 AHALLE 버전이 나오면 다시 설치해 주세요.';;
  ko:r_audio) echo '오디오 파일을 생성하지 못했어요. 설치를 취소합니다.';;
  ko:r_apkread) echo '블루투스 앱을 읽지 못했어요. 설치를 취소합니다.';;
  ko:r_apkanchor) echo '이 기기의 블루투스 앱은 아직 지원되지 않습니다. 기본 상태가 유지돼요.';;
  ko:r_apkbuild) echo '블루투스 앱 파일을 생성하지 못했어요. 설치를 취소합니다.';;
  en:title) echo 'AHALLE — aptX HD Adaptive LL Lossless Enabler';;
  en:modver) echo 'Module version:';;
  en:by) echo 'By EomukP (based on Shizuka by EmilyTsum)';;
  en:intro) echo 'Reads this device'\''s Bluetooth files and creates patched files made for this device.';;
  en:s1) echo '[1/4] Checking the device';;
  en:s2) echo '[2/4] Finding patch locations';;
  en:s3) echo '[3/4] Creating audio patch files';;
  en:s4) echo '[4/4] Creating the Bluetooth app patch files';;
  en:done) echo 'done';;
  en:failed) echo 'failed';;
  en:sec) echo ' s';;
  en:model) echo 'Model:';;
  en:firmware) echo 'Firmware:';;
  en:audio) echo 'Bluetooth audio:';;
  en:unknown) echo 'unknown';;
  en:finished) echo 'Finished.';;
  en:next) echo 'Next';;
  en:next1) echo ' 1. Reboot your device.';;
  en:next2) echo ' 2. In the KernelSU module list, tap "Action" on AHALLE to open the app, then tap "Enable".';;
  en:next3) echo '    (You can also open it from the home screen icon, but then AHALLE must be granted su permission.)';;
  en:upd) echo 'After a firmware update';;
  en:upd1) echo ' • After an update, once you get root again, AHALLE automatically';;
  en:upd2) echo '   rebuilds and applies its files. You do not need to install it again.';;
  en:upd3) echo ' • If the new firmware changed too much, nothing is changed and';;
  en:upd4) echo '   the device stays in its default state. Install the AHALLE version that supports the new firmware then.';;
  en:undo) echo 'If something goes wrong, tap "Disable" in the app to return to the default state.';;
  en:report) echo 'If you tried it, please report the result, success or failure, with your model and firmware. (Attach the app'\''s "Save report" file and install.log)';;
  en:n1) echo 'AHALLE is made for Samsung Galaxy devices with a Snapdragon chip.';;
  en:n2) echo 'On devices with other chips, or from other brands, it is very likely not to work.';;
  en:n3) echo 'It is not guaranteed to work, and the author is not responsible for any problems caused by its use.';;
  en:end) echo 'Your device is unchanged.';;
  en:details) echo '(Details: /data/adb/ahalle/install.log)';;
  en:r_noroot) echo 'Root access is required. Install from KernelSU.';;
  en:r_nobb) echo 'KernelSU was not found. Make sure you are installing from the KernelSU app.';;
  en:r_nogen) echo 'The module files are damaged. Download the zip again and reinstall.';;
  en:r_nohal) echo 'The Bluetooth audio method of this device could not be determined. Installation is canceled.';;
  en:r_noapk) echo 'The location of the Bluetooth app could not be determined. Installation is canceled.';;
  en:r_unread) echo 'A required system file could not be read. Installation is canceled.';;
  en:r_active) echo 'The previous version is enabled, so the original files cannot be read. Tap "Disable" in the app, reboot, then install again.';;
  en:r_search) echo 'An error occurred while searching for patch locations. Installation is canceled.';;
  en:r_fw) echo 'This device'\''s firmware is not supported yet. Nothing was changed and the device stays in its default state. Install the AHALLE version that supports this firmware when it is released.';;
  en:r_audio) echo 'The audio files could not be created. Installation is canceled.';;
  en:r_apkread) echo 'The Bluetooth app could not be read. Installation is canceled.';;
  en:r_apkanchor) echo 'This device'\''s Bluetooth app is not supported yet. The device stays in its default state.';;
  en:r_apkbuild) echo 'The Bluetooth app files could not be created. Installation is canceled.';;
  ja:title) echo 'AHALLE — aptX HD Adaptive LL Lossless Enabler';;
  ja:modver) echo 'モジュールバージョン:';;
  ja:by) echo '制作: EomukP (based on Shizuka by EmilyTsum)';;
  ja:intro) echo 'この端末の Bluetooth ファイルを読み取り、この端末に合わせたパッチファイルを生成します。';;
  ja:s1) echo '[1/4] 端末の確認';;
  ja:s2) echo '[2/4] パッチ位置の検索';;
  ja:s3) echo '[3/4] オーディオ用パッチファイルの生成';;
  ja:s4) echo '[4/4] Bluetooth アプリ用パッチファイルの生成';;
  ja:done) echo '完了';;
  ja:failed) echo '失敗';;
  ja:sec) echo '秒';;
  ja:model) echo 'モデル:';;
  ja:firmware) echo 'ファームウェア:';;
  ja:audio) echo 'Bluetooth オーディオ:';;
  ja:unknown) echo '不明';;
  ja:finished) echo '生成が完了しました。';;
  ja:next) echo '次の手順';;
  ja:next1) echo ' 1. 端末を再起動してください。';;
  ja:next2) echo ' 2. KernelSU のモジュール一覧で AHALLE の「アクション」をタップしてアプリを開き、「有効化」をタップしてください。';;
  ja:next3) echo '    (ホーム画面の AHALLE アイコンからも開けますが、その場合は AHALLE に su 権限を許可する必要があります。)';;
  ja:upd) echo 'ファームウェア更新後';;
  ja:upd1) echo ' • 更新後にもう一度ルート化すると、AHALLE が新しいファイルに合わせて自動的に';;
  ja:upd2) echo '   生成して適用します。再インストールは不要です。';;
  ja:upd3) echo ' • 新しいファームウェアの変更が大きく適用できない場合は、何も変更せず';;
  ja:upd4) echo '   標準の状態のままになります。その場合は、新しいファームウェアに対応した AHALLE が公開されたら再インストールしてください。';;
  ja:undo) echo '問題が起きたら、アプリで「無効化」をタップすると標準の状態に戻せます。';;
  ja:report) echo '試した場合は、成功・失敗にかかわらず、機種名、ファームウェア、結果を報告してください。(アプリの「レポートを保存」ファイルと install.log を添付)';;
  ja:n1) echo 'AHALLE は Snapdragon を搭載した Samsung Galaxy 向けに作られています。';;
  ja:n2) echo '他のチップを搭載した端末や他社の端末では、動作しない可能性が非常に高いです。';;
  ja:n3) echo '動作は保証されません。使用によって生じた問題について、制作者は責任を負いません。';;
  ja:end) echo '端末は標準の状態のままです。';;
  ja:details) echo '(詳細ログ: /data/adb/ahalle/install.log)';;
  ja:r_noroot) echo 'ルート権限が必要です。KernelSU からインストールしてください。';;
  ja:r_nobb) echo 'KernelSU が見つかりません。KernelSU アプリからインストールしているか確認してください。';;
  ja:r_nogen) echo 'モジュールファイルが破損しています。zip をダウンロードし直してインストールしてください。';;
  ja:r_nohal) echo 'この端末の Bluetooth オーディオ方式を特定できません。インストールを中止します。';;
  ja:r_noapk) echo 'Bluetooth アプリの場所を特定できません。インストールを中止します。';;
  ja:r_unread) echo '必要なシステムファイルを読み取れません。インストールを中止します。';;
  ja:r_active) echo '以前のバージョンが有効になっているため、元のファイルを読み取れません。アプリで「無効化」をタップして再起動し、もう一度インストールしてください。';;
  ja:r_search) echo 'パッチ位置の検索中にエラーが発生しました。インストールを中止します。';;
  ja:r_fw) echo 'この端末のファームウェアにはまだ対応していません。何も変更されず、標準の状態のままです。このファームウェアに対応した AHALLE が公開されたら再インストールしてください。';;
  ja:r_audio) echo 'オーディオファイルを生成できませんでした。インストールを中止します。';;
  ja:r_apkread) echo 'Bluetooth アプリを読み取れませんでした。インストールを中止します。';;
  ja:r_apkanchor) echo 'この端末の Bluetooth アプリにはまだ対応していません。標準の状態のままです。';;
  ja:r_apkbuild) echo 'Bluetooth アプリのファイルを生成できませんでした。インストールを中止します。';;
  zh:title) echo 'AHALLE — aptX HD Adaptive LL Lossless Enabler';;
  zh:modver) echo '模块版本:';;
  zh:by) echo '制作: EomukP (based on Shizuka by EmilyTsum)';;
  zh:intro) echo '读取本设备的蓝牙文件，并生成适合本设备的补丁文件。';;
  zh:s1) echo '[1/4] 检查设备';;
  zh:s2) echo '[2/4] 查找补丁位置';;
  zh:s3) echo '[3/4] 生成音频补丁文件';;
  zh:s4) echo '[4/4] 生成蓝牙应用补丁文件';;
  zh:done) echo '完成';;
  zh:failed) echo '失败';;
  zh:sec) echo '秒';;
  zh:model) echo '型号:';;
  zh:firmware) echo '固件:';;
  zh:audio) echo '蓝牙音频:';;
  zh:unknown) echo '未知';;
  zh:finished) echo '生成完毕。';;
  zh:next) echo '后续步骤';;
  zh:next1) echo ' 1. 请重启设备。';;
  zh:next2) echo ' 2. 在 KernelSU 的模块列表中点击 AHALLE 的“操作”打开应用，然后点击“启用”。';;
  zh:next3) echo '    (也可以从主屏幕图标打开，但这样需要授予 AHALLE su 权限。)';;
  zh:upd) echo '固件更新后';;
  zh:upd1) echo ' • 更新后重新获取 root，AHALLE 会按新文件自动生成并应用，';;
  zh:upd2) echo '   无需重新安装。';;
  zh:upd3) echo ' • 如果新固件变化过大而无法应用，将不做任何更改，';;
  zh:upd4) echo '   保持默认状态。此时请在支持新固件的 AHALLE 版本发布后重新安装。';;
  zh:undo) echo '出现问题时，在应用中点击“停用”即可恢复默认状态。';;
  zh:report) echo '如果您已试用，无论成功或失败，请反馈机型、固件和结果。(请附上应用的“保存报告”文件和 install.log)';;
  zh:n1) echo 'AHALLE 专为搭载骁龙芯片的三星 Galaxy 设备制作。';;
  zh:n2) echo '在搭载其他芯片的设备或其他品牌的设备上，很可能无法工作。';;
  zh:n3) echo '不保证可以正常运行，对因使用而产生的任何问题，作者概不负责。';;
  zh:end) echo '设备保持默认状态。';;
  zh:details) echo '(详细日志: /data/adb/ahalle/install.log)';;
  zh:r_noroot) echo '需要 root 权限。请通过 KernelSU 安装。';;
  zh:r_nobb) echo '未找到 KernelSU。请确认是通过 KernelSU 应用安装的。';;
  zh:r_nogen) echo '模块文件已损坏。请重新下载 zip 后安装。';;
  zh:r_nohal) echo '无法确定本设备的蓝牙音频方式。安装已取消。';;
  zh:r_noapk) echo '无法确定蓝牙应用的位置。安装已取消。';;
  zh:r_unread) echo '无法读取所需的系统文件。安装已取消。';;
  zh:r_active) echo '旧版本处于启用状态，无法读取原始文件。请在应用中点击“停用”，重启后再安装。';;
  zh:r_search) echo '查找补丁位置时出错。安装已取消。';;
  zh:r_fw) echo '暂不支持本设备的固件。未做任何更改，保持默认状态。待支持该固件的 AHALLE 版本发布后，请重新安装。';;
  zh:r_audio) echo '无法生成音频文件。安装已取消。';;
  zh:r_apkread) echo '无法读取蓝牙应用。安装已取消。';;
  zh:r_apkanchor) echo '暂不支持本设备的蓝牙应用。保持默认状态。';;
  zh:r_apkbuild) echo '无法生成蓝牙应用文件。安装已取消。';;
  es:title) echo 'AHALLE — aptX HD Adaptive LL Lossless Enabler';;
  es:modver) echo 'Versión del módulo:';;
  es:by) echo 'Por EomukP (based on Shizuka by EmilyTsum)';;
  es:intro) echo 'Lee los archivos Bluetooth de este dispositivo y crea archivos de parche adaptados a él.';;
  es:s1) echo '[1/4] Comprobando el dispositivo';;
  es:s2) echo '[2/4] Buscando las ubicaciones del parche';;
  es:s3) echo '[3/4] Creando los archivos de parche de audio';;
  es:s4) echo '[4/4] Creando los archivos de parche de la app Bluetooth';;
  es:done) echo 'listo';;
  es:failed) echo 'fallo';;
  es:sec) echo ' s';;
  es:model) echo 'Modelo:';;
  es:firmware) echo 'Firmware:';;
  es:audio) echo 'Audio Bluetooth:';;
  es:unknown) echo 'desconocido';;
  es:finished) echo 'Terminado.';;
  es:next) echo 'Siguientes pasos';;
  es:next1) echo ' 1. Reinicia el dispositivo.';;
  es:next2) echo ' 2. En la lista de módulos de KernelSU, toca "Acción" en AHALLE para abrir la app y luego toca "Activar".';;
  es:next3) echo '    (También puedes abrirla desde el icono de la pantalla de inicio, pero entonces AHALLE necesita permiso su.)';;
  es:upd) echo 'Tras una actualización de firmware';;
  es:upd1) echo ' • Tras una actualización, cuando vuelvas a obtener root, AHALLE generará y aplicará';;
  es:upd2) echo '   automáticamente sus archivos. No hace falta reinstalarlo.';;
  es:upd3) echo ' • Si el nuevo firmware cambió demasiado, no se modifica nada y';;
  es:upd4) echo '   el dispositivo queda en su estado predeterminado. Instala entonces la versión de AHALLE compatible con el nuevo firmware.';;
  es:undo) echo 'Si algo sale mal, toca "Desactivar" en la app para volver al estado predeterminado.';;
  es:report) echo 'Si lo probaste, informa del resultado, éxito o fallo, con tu modelo y firmware. (Adjunta el archivo "Guardar informe" de la app y install.log)';;
  es:n1) echo 'AHALLE está hecho para dispositivos Samsung Galaxy con chip Snapdragon.';;
  es:n2) echo 'En dispositivos con otros chips o de otras marcas, es muy probable que no funcione.';;
  es:n3) echo 'No se garantiza que funcione y el autor no se hace responsable de los problemas causados por su uso.';;
  es:end) echo 'El dispositivo sigue en su estado predeterminado.';;
  es:details) echo '(Detalles: /data/adb/ahalle/install.log)';;
  es:r_noroot) echo 'Se necesita acceso root. Instala desde KernelSU.';;
  es:r_nobb) echo 'No se encontró KernelSU. Comprueba que instalas desde la app de KernelSU.';;
  es:r_nogen) echo 'Los archivos del módulo están dañados. Descarga el zip de nuevo y reinstala.';;
  es:r_nohal) echo 'No se pudo determinar el método de audio Bluetooth de este dispositivo. Se cancela la instalación.';;
  es:r_noapk) echo 'No se pudo determinar la ubicación de la app Bluetooth. Se cancela la instalación.';;
  es:r_unread) echo 'No se pudo leer un archivo del sistema necesario. Se cancela la instalación.';;
  es:r_active) echo 'La versión anterior está activada, por lo que no se pueden leer los archivos originales. Toca "Desactivar" en la app, reinicia y vuelve a instalar.';;
  es:r_search) echo 'Se produjo un error al buscar las ubicaciones del parche. Se cancela la instalación.';;
  es:r_fw) echo 'El firmware de este dispositivo aún no es compatible. No se cambió nada y el dispositivo sigue en su estado predeterminado. Instala la versión de AHALLE compatible con este firmware cuando se publique.';;
  es:r_audio) echo 'No se pudieron crear los archivos de audio. Se cancela la instalación.';;
  es:r_apkread) echo 'No se pudo leer la app Bluetooth. Se cancela la instalación.';;
  es:r_apkanchor) echo 'La app Bluetooth de este dispositivo aún no es compatible. El dispositivo sigue en su estado predeterminado.';;
  es:r_apkbuild) echo 'No se pudieron crear los archivos de la app Bluetooth. Se cancela la instalación.';;
  fr:title) echo 'AHALLE — aptX HD Adaptive LL Lossless Enabler';;
  fr:modver) echo 'Version du module :';;
  fr:by) echo 'Par EomukP (based on Shizuka by EmilyTsum)';;
  fr:intro) echo 'Lit les fichiers Bluetooth de cet appareil et crée des fichiers de correctif adaptés à celui-ci.';;
  fr:s1) echo '[1/4] Vérification de l'\''appareil';;
  fr:s2) echo '[2/4] Recherche des emplacements du correctif';;
  fr:s3) echo '[3/4] Création des fichiers de correctif audio';;
  fr:s4) echo '[4/4] Création des fichiers de correctif de l'\''application Bluetooth';;
  fr:done) echo 'terminé';;
  fr:failed) echo 'échec';;
  fr:sec) echo ' s';;
  fr:model) echo 'Modèle :';;
  fr:firmware) echo 'Firmware :';;
  fr:audio) echo 'Audio Bluetooth :';;
  fr:unknown) echo 'inconnu';;
  fr:finished) echo 'Terminé.';;
  fr:next) echo 'Étapes suivantes';;
  fr:next1) echo ' 1. Redémarrez l'\''appareil.';;
  fr:next2) echo ' 2. Dans la liste des modules de KernelSU, touchez « Action » sur AHALLE pour ouvrir l'\''application, puis touchez « Activer ».';;
  fr:next3) echo '    (Vous pouvez aussi l'\''ouvrir depuis l'\''icône de l'\''écran d'\''accueil, mais AHALLE doit alors recevoir l'\''autorisation su.)';;
  fr:upd) echo 'Après une mise à jour du firmware';;
  fr:upd1) echo ' • Après une mise à jour, une fois le root de nouveau obtenu, AHALLE génère et applique';;
  fr:upd2) echo '   automatiquement ses fichiers. Aucune réinstallation n'\''est nécessaire.';;
  fr:upd3) echo ' • Si le nouveau firmware a trop changé, rien n'\''est modifié et';;
  fr:upd4) echo '   l'\''appareil reste à l'\''état par défaut. Installez alors la version d'\''AHALLE compatible avec le nouveau firmware.';;
  fr:undo) echo 'En cas de problème, touchez « Désactiver » dans l'\''application pour revenir à l'\''état par défaut.';;
  fr:report) echo 'Si vous l'\''avez essayé, signalez le résultat, succès ou échec, avec votre modèle et votre firmware. (Joignez le fichier « Enregistrer le rapport » de l'\''application et install.log)';;
  fr:n1) echo 'AHALLE est conçu pour les appareils Samsung Galaxy équipés d'\''une puce Snapdragon.';;
  fr:n2) echo 'Sur les appareils dotés d'\''autres puces ou d'\''autres marques, il est très probable qu'\''il ne fonctionne pas.';;
  fr:n3) echo 'Son fonctionnement n'\''est pas garanti et l'\''auteur n'\''est pas responsable des problèmes causés par son utilisation.';;
  fr:end) echo 'L'\''appareil reste à l'\''état par défaut.';;
  fr:details) echo '(Détails : /data/adb/ahalle/install.log)';;
  fr:r_noroot) echo 'L'\''accès root est requis. Installez depuis KernelSU.';;
  fr:r_nobb) echo 'KernelSU est introuvable. Vérifiez que vous installez depuis l'\''application KernelSU.';;
  fr:r_nogen) echo 'Les fichiers du module sont endommagés. Téléchargez à nouveau le zip et réinstallez.';;
  fr:r_nohal) echo 'La méthode audio Bluetooth de cet appareil n'\''a pas pu être déterminée. L'\''installation est annulée.';;
  fr:r_noapk) echo 'L'\''emplacement de l'\''application Bluetooth n'\''a pas pu être déterminé. L'\''installation est annulée.';;
  fr:r_unread) echo 'Un fichier système nécessaire n'\''a pas pu être lu. L'\''installation est annulée.';;
  fr:r_active) echo 'La version précédente est activée, les fichiers d'\''origine ne peuvent donc pas être lus. Touchez « Désactiver » dans l'\''application, redémarrez, puis réinstallez.';;
  fr:r_search) echo 'Une erreur s'\''est produite lors de la recherche des emplacements du correctif. L'\''installation est annulée.';;
  fr:r_fw) echo 'Le firmware de cet appareil n'\''est pas encore pris en charge. Rien n'\''a été modifié et l'\''appareil reste à l'\''état par défaut. Installez la version d'\''AHALLE compatible avec ce firmware dès sa sortie.';;
  fr:r_audio) echo 'Les fichiers audio n'\''ont pas pu être créés. L'\''installation est annulée.';;
  fr:r_apkread) echo 'L'\''application Bluetooth n'\''a pas pu être lue. L'\''installation est annulée.';;
  fr:r_apkanchor) echo 'L'\''application Bluetooth de cet appareil n'\''est pas encore prise en charge. L'\''appareil reste à l'\''état par défaut.';;
  fr:r_apkbuild) echo 'Les fichiers de l'\''application Bluetooth n'\''ont pas pu être créés. L'\''installation est annulée.';;
  *) echo "$1";;
 esac
}
CUR=0
# Step times come from /proc/uptime (seconds with two decimals): under 10 s one decimal, else whole seconds.
uptime_now() { read -r up _ < /proc/uptime; echo "$up"; }
STEP_T0=0
step_line() { STEP_T0=$(uptime_now); ui "$(t "s$1")"; }
step_result() {
 took=$("$BB" awk -v a="$STEP_T0" -v b="$(uptime_now)" 'BEGIN{d=b-a; if(d<10) printf "%.1f", d; else printf "%d", d+0.5}')
 ui "      $(t "$2") ($took$(t sec))"
}
# fail REASON_KEY "developer message": the user sees the failed step and the reason, the log keeps the details.
fail() {
 echo "ahalle-generate: $2" >&2
 [ "$CUR" -lt 2 ] || step_result "$CUR" failed
 ui ''
 ui "$(t "$1")"
 ui ''
 ui "$(t end)"
 ui "$(t details)"
 exit 1
}
say() { echo "ahalle-generate: $*"; }

modver=
while IFS='=' read -r mk mv;do [ "$mk" = version ] && modver=$mv;done < "$MODDIR/module.prop" 2>/dev/null || true
ui "$(t title)"
ui "$(t modver) ${modver:-?}"
ui "$(t by)"
ui ''
[ "$(id -u)" = 0 ] || fail r_noroot 'root required'
[ -x "$BB" ] || fail r_nobb 'KernelSU busybox unavailable'
[ -s "$G/tools.jar" ] && [ -s "$G/apktool.jar" ] || fail r_nogen 'generator files missing'

ui "$(t intro)"
ui ''
CUR=1
step_line 1
model=$(getprop ro.product.model);fwv=$(getprop ro.build.version.incremental)
shown=$model
kind=$("$BB" sh "$MODDIR/hal-kind.sh") || true
case "$kind" in seh) kindname='Samsung SEH';; aosp) kindname='AOSP';; *) kindname=$(t unknown);; esac
ui "      $(t model) $shown"
ui "      $(t firmware) $fwv"
ui "      $(t audio) $kindname"
say "device $model $fwv; audio HAL kind: ${kind:-none}"
case "$kind" in
 seh) HAL=/vendor/lib64/libsehbluetooth_audio_session_aidl.so;template=seh;;
 aosp) HAL=/vendor/lib64/libbluetooth_audio_session_aidl.so;template=aosp;;
 *) fail r_nohal "audio HAL not recognized (${kind:-none})";;
esac
[ -f "$MODDIR/profiles/$template.sh" ] || fail r_nogen "profile template missing: $template"
NATIVE=/apex/com.android.bt/lib64/libbluetooth_jni.so
OFFLOAD=/vendor/lib64/btaudio_offload_if.so
FRAMEWORK=/apex/com.android.bt/javalib/framework-bluetooth.jar
APK=$(pm path com.android.bluetooth 2>/dev/null | "$BB" sed -n 's/^package://p' | "$BB" head -n 1)
case "$APK" in /apex/com.android.bt/app/*/Bluetooth.apk) ;; *) fail r_noapk "Bluetooth APK path not recognized: ${APK:-none}";; esac
for f in "$NATIVE" "$HAL" "$APK" "$OFFLOAD" "$FRAMEWORK";do [ -r "$f" ] || fail r_unread "stock file unreadable: $f";done

W="$MODDIR/gen.tmp"
rm -rf "$W"
mkdir -p "$W" "$MODDIR/stock" "$MODDIR/payload"
trap 'rm -rf "$W"' EXIT
RUN() { AHALLE_TMP="$W" CLASSPATH="$G/tools.jar:$G/apktool.jar" "$BB" timeout 600 /system/bin/app_process /system/bin AhalleRun "$@"; }

# A previous install of this module may still be mounted over the HAL: read the stock file it saved.
digest() { "$BB" sha256sum "$1" | "$BB" cut -d' ' -f1; }
stock_hal="$HAL"
live=$(digest "$HAL")
if [ -n "$OLD" ] && [ -s "$OLD/payloads.sha256" ] && "$BB" grep -q "^$live " "$OLD/payloads.sha256";then
 [ -s "$OLD/stock/${HAL##*/}" ] || fail r_active 'the installed HAL is already patched and no stock copy was saved; disable the module, reboot, then install again'
 stock_hal="$OLD/stock/${HAL##*/}"
 say 'using the saved stock HAL of the previous install'
fi
cp "$stock_hal" "$W/hal.so"
stock_digest=$(digest "$W/hal.so")
[ -s "$MODDIR/stock/${HAL##*/}" ] && [ "$(digest "$MODDIR/stock/${HAL##*/}")" = "$stock_digest" ] || cp "$W/hal.so" "$MODDIR/stock/${HAL##*/}"

CUR=2
step_line 2
say 'finding the patch addresses'
RUN locate --recipe "$G/recipes/$kind.json" --jni "$NATIVE" --hal "$W/hal.so" --xz "$BB|xzcat" --out "$W/loc.json" || fail r_search 'address search failed'
if "$BB" grep -q ERROR "$W/loc.json";then
 "$BB" grep ERROR "$W/loc.json" | "$BB" cut -c1-200 >&2
 fail r_fw 'this firmware differs from what the recipe knows; nothing was changed'
fi
step_result 2 done

CUR=3
step_line 3
say 'writing the native library'
RUN finalize --recipe "$G/recipes/$kind.json" --loc "$W/loc.json" --payload "$G/native.raw" --stock "$NATIVE" --flavor native --out "$W/native.so" || fail r_audio 'native finalize failed'
say 'writing the audio HAL'
RUN finalize --recipe "$G/recipes/$kind.json" --loc "$W/loc.json" --payload "$G/hal.raw" --stock "$W/hal.so" --flavor hal --out "$W/hal-out.so" || fail r_audio 'HAL finalize failed'
step_result 3 done

CUR=4
step_line 4
say 'patching the Bluetooth app'
cp "$APK" "$W/stock.apk"
RUN apktool d -r -f -o "$W/dec" "$W/stock.apk" >"$W/apktool-d.log" 2>&1 || { "$BB" tail -n 5 "$W/apktool-d.log" >&2; fail r_apkread 'APK decode failed'; }
RUN patch "$W/dec" "$G/recipes/apk-$kind.json" "$W/apk-report.json" || fail r_apkanchor 'APK edit anchors not found; nothing was changed'
RUN apktool b --copy-original -o "$W/apk-unaligned.apk" "$W/dec" >"$W/apktool-b.log" 2>&1 || { "$BB" tail -n 5 "$W/apktool-b.log" >&2; fail r_apkbuild 'APK build failed'; }
RUN align "$W/apk-unaligned.apk" "$W/apk.apk" || fail r_apkbuild 'APK alignment failed'
step_result 4 done

# Publish: payloads, then manifests last, so a half-written run never looks complete.
NATIVE_PAYLOAD=patched-libbluetooth_jni.so
HAL_PAYLOAD=patched-${HAL##*/}
APK_PAYLOAD=patched-Bluetooth.apk
rm -f "$MODDIR/payload"/*
cp "$W/native.so" "$MODDIR/payload/$NATIVE_PAYLOAD"
cp "$W/hal-out.so" "$MODDIR/payload/$HAL_PAYLOAD"
cp "$W/apk.apk" "$MODDIR/payload/$APK_PAYLOAD"
printf 'persist.vendor.qcom.bluetooth.aptxadaptiver2_1_support=true\n' > "$MODDIR/payload/runtime.prop"
{
 for n in "$NATIVE_PAYLOAD" "$HAL_PAYLOAD" "$APK_PAYLOAD" runtime.prop;do echo "$(digest "$MODDIR/payload/$n") $n";done
} > "$MODDIR/payloads.sha256.new"
{
 echo "$(digest "$NATIVE") $NATIVE"
 echo "$stock_digest $HAL"
 echo "$(digest "$W/stock.apk") $APK"
 echo "$(digest "$OFFLOAD") $OFFLOAD"
 echo "$(digest "$FRAMEWORK") $FRAMEWORK"
} > "$MODDIR/inputs.sha256.new"

# The profile of this phone: the reviewed template for its HAL kind with this firmware's APK path.
# Controller (QHS) edits stay only where the template's own controller files match exactly.
profile="$MODDIR/profiles/generated.sh"
"$BB" sed "s|^APK=.*|APK=$APK|;s|^HAL=.*|HAL=$HAL|;s|^HAL_PAYLOAD=.*|HAL_PAYLOAD=$HAL_PAYLOAD|" "$MODDIR/profiles/$template.sh" > "$profile.new"
qhs_ok=false
if [ "$kind" = seh ];then
 fw=$("$BB" sed -n 's/^QHS_FIRMWARE_PATH=//p' "$profile.new");fwsha=$("$BB" sed -n 's/^QHS_FIRMWARE_SHA=//p' "$profile.new")
 nv=$("$BB" sed -n 's/^QHS_NVM_PATH=//p' "$profile.new");nvsha=$("$BB" sed -n 's/^QHS_NVM_ORIGINAL=//p' "$profile.new");nvdone=$("$BB" sed -n 's/^QHS_NVM_PATCHED=//p' "$profile.new")
 if [ -r "$fw" ] && [ -r "$nv" ] && [ "$(digest "$fw")" = "$fwsha" ] && { [ "$(digest "$nv")" = "$nvsha" ] || [ "$(digest "$nv")" = "$nvdone" ]; };then qhs_ok=true;fi
fi
if [ "$qhs_ok" != true ];then printf '\nQHS_SUPPORTED=false\nQHS_DEFAULT_ENABLED=false\n' >> "$profile.new";fi
mv -f "$profile.new" "$profile"
echo generated > "$MODDIR/device-profile"
mv -f "$MODDIR/inputs.sha256.new" "$MODDIR/inputs.sha256"
mv -f "$MODDIR/payloads.sha256.new" "$MODDIR/payloads.sha256"
mkdir -p "$MODDIR/proofs"
digest "$MODDIR/payloads.sha256" > "$MODDIR/proofs/offline-ready"
say "done: payloads written for $kind (controller QHS edits: $qhs_ok)"

ui ''
ui "$(t finished)"
ui ''
ui "$(t next)"
ui "$(t next1)"
ui "$(t next2)"
ui "$(t next3)"
ui ''
ui "$(t upd)"
ui "$(t upd1)"
ui "$(t upd2)"
ui "$(t upd3)"
ui "$(t upd4)"
ui ''
ui "$(t undo)"
ui "$(t report)"
ui ''
ui "$(t n1)"
ui "$(t n2)"
ui "$(t n3)"
