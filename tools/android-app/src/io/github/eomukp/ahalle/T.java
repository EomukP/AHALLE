// SPDX-License-Identifier: GPL-2.0-only
// Copyright (C) 2026 EomukP
package io.github.eomukp.ahalle;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Tiny translation table. The English text is the key; unknown text is shown as is,
 * so raw module output simply stays English. Order of values: ko, ja, zh, es, fr.
 * To add a language, add its code to LANGS and one more value to every row.
 */
final class T {
    private static final String[] LANGS = { "ko", "ja", "zh", "es", "fr" };
    private static final Map<String, String[]> TABLE = new HashMap<>();
    private static int index = -2;

    private static void add(String en, String ko, String ja, String zh, String es, String fr) { TABLE.put(en, new String[] { ko, ja, zh, es, fr }); }

    /** Pick the language: a code such as "ko", or empty to follow the system. */
    static void use(String code) {
        String lang = code == null || code.isEmpty() ? Locale.getDefault().getLanguage() : code;
        index = -1;
        for (int i = 0; i < LANGS.length; i++) if (LANGS[i].equals(lang)) index = i;
    }

    static String t(String en) {
        if (en == null) return null;
        if (index == -2) use("");
        if (index < 0) return en;
        String[] row = TABLE.get(en);
        return row == null ? en : row[index];
    }

    static String f(String pattern, Object... args) { return String.format(t(pattern), args); }

    static {
        add("Unavailable until enabled.", "활성화해야 사용할 수 있습니다.", "有効にすると使えます", "启用后即可使用", "Disponibles al activar", "Disponibles une fois activé");
        add("Language", "언어", "言語", "语言", "Idioma", "Langue");
        add("Theme", "테마", "テーマ", "主题", "Tema", "Thème");
        add("Light", "라이트", "ライト", "浅色", "Claro", "Clair");
        add("Dark", "다크", "ダーク", "深色", "Oscuro", "Sombre");
        add("System default", "시스템 설정 따르기", "システムの既定", "跟随系统", "Predeterminado del sistema", "Par défaut du système");
        add("App", "앱", "アプリ", "应用", "App", "Application");
        add("Refresh", "새로 고침", "更新", "刷新", "Actualizar", "Actualiser");
        add("Copy status", "상태 복사", "状態をコピー", "复制状态", "Copiar estado", "Copier l'état");
        add("Copied to clipboard", "복사되었습니다", "クリップボードにコピーしました", "已复制到剪贴板", "Copiado al portapapeles", "Copié dans le presse-papiers");
        add("Working…", "작업 중…", "処理中…", "处理中…", "Procesando…", "Traitement…");
        add("Open KernelSU manually.", "KernelSU를 직접 열어 주세요.", "KernelSU を手動で開いてください", "请手动打开 KernelSU", "Abre KernelSU manualmente", "Ouvrez KernelSU manuellement");
        add("Done", "확인", "閉じる", "完成", "Listo", "OK");
        add("Copy", "복사", "コピー", "复制", "Copiar", "Copier");
        add("Cancel", "취소", "キャンセル", "取消", "Cancelar", "Annuler");
        add("No options available.", "선택 가능한 옵션이 없습니다.", "選択できるオプションがありません", "没有可选项", "No hay opciones disponibles", "Aucune option disponible");
        add("Pick the quality, then switch", "음질을 고르고 전환하세요", "音質を選んで切り替えます", "选择音质后切换", "Elige la calidad y cambia", "Choisissez la qualité, puis basculez");
        add("MODE", "모드", "モード", "模式", "MODO", "MODE");
        add("If there is no sound after changing the sample rate, turn the headset off and on.", "샘플링 레이트를 바꾼 뒤 소리가 나지 않으면 헤드셋을 껐다 켜세요.", "サンプリングレートを変えても音が出ない場合は、ヘッドセットの電源を入れ直してください。", "更改采样率后如果没有声音，请关闭并重新打开耳机。", "Si no hay sonido tras cambiar la frecuencia de muestreo, apaga y vuelve a encender los auriculares.", "Si le son est coupé après le changement de fréquence d'échantillonnage, éteignez puis rallumez le casque.");
        add("Updates", "업데이트", "アップデート", "更新", "Actualizaciones", "Mises à jour");
        add("Check for updates", "업데이트 확인", "アップデートを確認", "检查更新", "Buscar actualizaciones", "Rechercher des mises à jour");
        add("Look for a newer AHALLE on GitHub when the app opens. GitHub can see your IP address.", "앱을 열 때 GitHub에서 새 AHALLE가 있는지 확인합니다. GitHub에는 사용자의 IP 주소가 보입니다.", "アプリを開くときに GitHub で新しい AHALLE を確認します。GitHub にはあなたの IP アドレスが見えます。", "打开应用时在 GitHub 上查找新版 AHALLE。GitHub 能看到你的 IP 地址。", "Busca una versión más reciente de AHALLE en GitHub al abrir la app. GitHub puede ver tu dirección IP.", "Recherche une version plus récente d'AHALLE sur GitHub à l'ouverture de l'app. GitHub peut voir votre adresse IP.");
        add("Check now", "지금 확인", "今すぐ確認", "立即检查", "Comprobar ahora", "Vérifier maintenant");
        add("AHALLE %s is available", "AHALLE %s 버전이 있습니다", "AHALLE %s が利用可能です", "AHALLE %s 已发布", "AHALLE %s está disponible", "AHALLE %s est disponible");
        add("Open", "열기", "開く", "打开", "Abrir", "Ouvrir");
        add("You have the latest version.", "최신 버전입니다.", "最新バージョンです。", "已是最新版本。", "Tienes la última versión.", "Vous avez la dernière version.");
        add("Could not check for updates.", "업데이트를 확인하지 못했습니다.", "アップデートを確認できませんでした。", "无法检查更新。", "No se pudo buscar actualizaciones.", "Impossible de rechercher des mises à jour.");
        add("Report a problem", "문제 신고", "問題を報告", "报告问题", "Informar de un problema", "Signaler un problème");
        add("Saves a report and opens the GitHub issue form", "보고서를 저장하고 GitHub 이슈 양식을 엽니다", "レポートを保存し、GitHub の Issue フォームを開きます", "保存报告并打开 GitHub 问题表单", "Guarda un informe y abre el formulario de incidencias de GitHub", "Enregistre un rapport et ouvre le formulaire de ticket GitHub");
        add("Report saved. Attach it to the issue.", "보고서를 저장했습니다. 이슈에 첨부하세요.", "レポートを保存しました。Issue に添付してください。", "报告已保存。请将其附加到问题中。", "Informe guardado. Adjúntalo a la incidencia.", "Rapport enregistré. Joignez-le au ticket.");
        add("AHALLE is still starting", "AHALLE가 아직 시작 중입니다", "AHALLE はまだ起動中です", "AHALLE 仍在启动", "AHALLE todavía se está iniciando", "AHALLE démarre encore");
        add("The module is still setting up after boot. Wait a minute and try again.", "모듈이 부팅 후 준비 중입니다. 잠시 기다린 뒤 다시 시도하세요.", "モジュールは起動後の準備中です。1 分ほど待ってからもう一度お試しください。", "模块在开机后仍在准备中。请稍等片刻再试。", "El módulo aún se está preparando tras el arranque. Espera un minuto e inténtalo de nuevo.", "Le module termine encore sa préparation après le démarrage. Patientez une minute puis réessayez.");
        add("Update channel", "업데이트 채널", "アップデートチャンネル", "更新渠道", "Canal de actualizaciones", "Canal de mises à jour");
        add("Stable", "안정", "安定版", "稳定版", "Estable", "Stable");
        add("Beta", "베타", "ベータ", "测试版", "Beta", "Bêta");
        add("Tested releases only.", "검증된 정식 릴리스만 받습니다.", "検証済みの正式リリースのみ。", "仅限经过验证的正式版本。", "Solo versiones probadas.", "Versions testées uniquement.");
        add("New builds before they are final. May have bugs. You also get stable releases.", "정식 전의 새 빌드입니다. 문제가 있을 수 있습니다. 안정 릴리스도 함께 받습니다.", "正式版の前の新しいビルドです。不具合がある場合があります。安定版も受け取ります。", "正式发布前的新版本，可能有问题。也会收到稳定版。", "Compilaciones nuevas antes de ser finales. Pueden tener errores. También recibes las versiones estables.", "Nouvelles versions avant leur sortie finale. Elles peuvent contenir des bogues. Vous recevez aussi les versions stables.");
        add("SAMPLE RATE · kHz", "샘플링 레이트 · kHz", "サンプリングレート · kHz", "采样率 · kHz", "FRECUENCIA DE MUESTREO · kHz", "FRÉQUENCE D'ÉCHANTILLONNAGE · kHz");
        add("BIT DEPTH", "비트 심도", "ビット深度", "位深", "PROFUNDIDAD DE BITS", "PROFONDEUR DE BITS");
        add("Low latency", "저지연", "低遅延", "低延迟", "Baja latencia", "Faible latence");
        add("High quality", "고음질", "高音質", "高音质", "Alta calidad", "Haute qualité");
        add("Switch to %s", "전환: %s", "%s に切り替え", "切换到 %s", "Cambiar a %s", "Passer à %s");
        add("Switching to %s", "전환 중: %s", "%s に切り替え中", "正在切换到 %s", "Cambiando a %s", "Passage à %s");
        add("Now using %s. No sound? Reconnect the headset.", "%s 코덱으로 전환됨. 소리가 안 나면 헤드셋을 다시 연결하세요.", "%s に切り替えました。音が出ない場合はヘッドセットを再接続してください。", "已切换到 %s。无声音请重新连接耳机。", "Usando %s. ¿Sin sonido? Reconecta los auriculares.", "%s activé. Pas de son ? Reconnectez le casque.");
        add("Could not switch to %s. Reconnect the headset and retry.", "%s 코덱으로 전환하지 못했습니다. 헤드셋을 다시 연결한 뒤 시도하세요.", "%s に切り替えられませんでした。ヘッドセットを再接続して再試行してください。", "无法切换到 %s。请重新连接耳机后重试。", "No se pudo cambiar a %s. Reconecta los auriculares e inténtalo de nuevo.", "Impossible de passer à %s. Reconnectez le casque et réessayez.");
        add("Module connection failed", "모듈 연결 실패", "モジュール接続に失敗", "模块连接失败", "Error al conectar con el módulo", "Échec de connexion au module");
        add("AHALLE module unavailable", "AHALLE 모듈 연결 실패", "AHALLE モジュールを利用できません", "AHALLE 模块不可用", "Módulo de AHALLE no disponible", "Module AHALLE indisponible");
        add("Request root and retry", "root 권한 요청 후 재시도", "root を要求して再試行", "请求 root 并重试", "Solicitar root y reintentar", "Demander root et réessayer");
        add("Request root and reconnect", "root 권한을 요청해 다시 연결", "root を要求して再接続", "请求 root 并重新连接", "Pide root y reconecta", "Demande root et reconnecte");
        add("Open KernelSU", "KernelSU 열기", "KernelSU を開く", "打开 KernelSU", "Abrir KernelSU", "Ouvrir KernelSU");
        add("Check AHALLE's root access in KernelSU", "KernelSU에서 AHALLE의 root 권한 확인", "KernelSU で AHALLE の root 権限を確認", "在 KernelSU 中检查 AHALLE 的 root 权限", "Revisa el acceso root de AHALLE en KernelSU", "Vérifiez l'accès root d'AHALLE dans KernelSU");
        add("Close", "닫기", "閉じる", "关闭", "Cerrar", "Fermer");
        add("In progress", "진행 중", "実行中", "进行中", "En curso", "En cours");
        add("Switch failed", "전환 실패", "切り替えに失敗", "切换失败", "Error al cambiar", "Échec du changement");
        add("Something went wrong", "오류", "問題が発生しました", "出现问题", "Algo salió mal", "Un problème est survenu");
        add("SWITCHING CODEC", "코덱 전환 중", "コーデック切り替え中", "正在切换编解码器", "CAMBIANDO CÓDEC", "CHANGEMENT DE CODEC");
        add("CONNECTING", "연결 중", "接続中", "连接中", "CONECTANDO", "CONNEXION");
        add("CONNECTED", "연결됨", "接続済み", "已连接", "CONECTADO", "CONNECTÉ");
        add("NO HEADSET", "연결된 헤드셋 없음", "ヘッドセットなし", "无耳机", "SIN AURICULARES", "AUCUN CASQUE");
        add("Run AHALLE through a root manager such as KernelSU, or grant AHALLE su permission.", "KernelSU 등 su 관리자를 통해 실행하거나, AHALLE에 su 권한을 허용해 주세요.", "KernelSU などの su 管理アプリから実行するか、AHALLE に su 権限を許可してください。", "请通过 KernelSU 等 su 管理器运行,或授予 AHALLE su 权限。", "Ejecuta AHALLE desde un gestor de root como KernelSU o concede permiso su a AHALLE.", "Lancez AHALLE via un gestionnaire root comme KernelSU, ou accordez la permission su à AHALLE.");
        add("Root is not available. Run AHALLE through a root manager such as KernelSU, or grant AHALLE su permission, then retry.", "root를 사용할 수 없어요. KernelSU 등 su 관리자를 통해 실행하거나 AHALLE에 su 권한을 허용한 뒤 다시 시도해 주세요.", "root を使えません。KernelSU などの su 管理アプリから実行するか、AHALLE に su 権限を許可してから再試行してください。", "无法使用 root。请通过 KernelSU 等 su 管理器运行,或授予 AHALLE su 权限后重试。", "Root no está disponible. Ejecuta AHALLE desde un gestor de root como KernelSU o concede permiso su a AHALLE y reintenta.", "Root indisponible. Lancez AHALLE via un gestionnaire root comme KernelSU, ou accordez la permission su à AHALLE, puis réessayez.");
        add("Root was not granted to AHALLE. Run AHALLE through a root manager such as KernelSU, or grant AHALLE su permission, then retry.", "AHALLE에 root 권한이 없어요. KernelSU 등 su 관리자를 통해 실행하거나 AHALLE에 su 권한을 허용한 뒤 다시 시도해 주세요.", "AHALLE に root 権限がありません。KernelSU などの su 管理アプリから実行するか、AHALLE に su 権限を許可してから再試行してください。", "AHALLE 未获得 root 权限。请通过 KernelSU 等 su 管理器运行,或授予 AHALLE su 权限后重试。", "AHALLE no tiene root. Ejecuta AHALLE desde un gestor de root como KernelSU o concede permiso su a AHALLE y reintenta.", "AHALLE n'a pas root. Lancez AHALLE via un gestionnaire root comme KernelSU, ou accordez la permission su à AHALLE, puis réessayez.");
        add("Root did not answer. Grant AHALLE su permission in your root manager, then retry.", "root가 응답하지 않아요. su 관리자에서 AHALLE에 su 권한을 허용한 뒤 다시 시도해 주세요.", "root が応答しません。su 管理アプリで AHALLE に su 権限を許可してから再試行してください。", "root 无响应。请在 su 管理器中授予 AHALLE su 权限后重试。", "Root no responde. Concede permiso su a AHALLE en tu gestor de root y reintenta.", "Root ne répond pas. Accordez la permission su à AHALLE dans votre gestionnaire root, puis réessayez.");
        add("Save report", "보고서 저장", "レポートを保存", "保存报告", "Guardar informe", "Enregistrer le rapport");
        add("Status report as a file for bug reports", "오류 제보용 상태 보고서 파일", "不具合報告用のステータスファイル", "用于反馈问题的状态报告文件", "Informe de estado para reportar errores", "Rapport d'état pour signaler un bug");
        add("Report saved.", "보고서를 저장했습니다.", "レポートを保存しました。", "报告已保存。", "Informe guardado.", "Rapport enregistré.");
        add("This phone's Bluetooth audio HAL is not the one this build supports, so nothing was changed.", "이 폰의 블루투스 오디오 HAL이 이 빌드가 지원하는 방식이 아니어서 아무것도 바꾸지 않았습니다.", "この端末の Bluetooth オーディオ HAL は、このビルドが対応する方式ではないため、何も変更していません。", "此手机的蓝牙音频 HAL 不是此版本支持的类型，因此未做任何更改。", "El HAL de audio Bluetooth de este teléfono no es el que admite esta versión, así que no se cambió nada.", "Le HAL audio Bluetooth de ce téléphone n'est pas celui pris en charge par cette version ; rien n'a été modifié.");
        add("ENABLING", "활성화 중", "有効化中", "正在启用", "ACTIVANDO", "ACTIVATION");
        add("Enabling…", "활성화하는 중…", "有効化しています…", "正在启用…", "Activando…", "Activation…");
        add("Enabling", "활성화 중", "有効化中", "正在启用", "Activando", "Activation");
        add("Bluetooth restarts for a moment.", "블루투스가 잠시 다시 시작됩니다.", "Bluetooth が一時的に再起動します。", "蓝牙将短暂重启。", "Bluetooth se reinicia un momento.", "Le Bluetooth redémarre brièvement.");
        add("Connecting to module…", "모듈 연결 중…", "モジュールに接続中…", "正在连接模块…", "Conectando con el módulo…", "Connexion au module…");
        add("No active device", "연결된 기기 없음", "アクティブな機器なし", "无活动设备", "Ningún dispositivo activo", "Aucun appareil actif");
        add("Unknown codec", "알 수 없음", "不明なコーデック", "未知编解码器", "Códec desconocido", "Codec inconnu");
        add("Connect a headset", "헤드셋을 연결하세요", "ヘッドセットを接続", "请连接耳机", "Conecta unos auriculares", "Connectez un casque");
        add("Playing", "재생 중", "再生中", "播放中", "Reproduciendo", "Lecture");
        add("Idle", "대기 중", "待機中", "空闲", "Inactivo", "Inactif");
        add("Reconnecting audio…", "오디오 재연결 중…", "オーディオを再接続中…", "正在重新连接音频…", "Reconectando audio…", "Reconnexion audio…");
        add("Zygisk setup needed", "Zygisk 설정 필요", "Zygisk の設定が必要です", "需要设置 Zygisk", "Se necesita configurar Zygisk", "Configuration de Zygisk requise");
        add("Turn on the Enabler", "Enabler 활성화", "Enabler を有効にする", "启用 Enabler", "Activar el Enabler", "Activer l'Enabler");
        add("Unlock aptX HD, Adaptive, LL and Lossless. Bluetooth reconnects briefly.", "aptX HD, Adaptive, LL, Lossless 사용 가능. 블루투스가 잠시 재연결됩니다.", "aptX HD・Adaptive・LL・Lossless を使用可能に。Bluetooth が一時的に再接続されます。", "可使用 aptX HD、Adaptive、LL、Lossless。蓝牙将短暂重连。", "Habilita aptX HD, Adaptive, LL y Lossless. Bluetooth se reconecta un momento.", "Active aptX HD, Adaptive, LL et Lossless. Le Bluetooth se reconnecte brièvement.");
        add("ENABLE", "활성화", "有効化", "启用", "ACTIVAR", "ACTIVER");
        add("Settings", "설정", "設定", "设置", "Ajustes", "Réglages");
        add("About", "앱 정보", "情報", "关于", "Acerca de", "À propos");
        add("Connect a Bluetooth device", "블루투스 기기 연결", "Bluetooth 機器を接続", "连接蓝牙设备", "Conectar un dispositivo Bluetooth", "Connecter un appareil Bluetooth");
        add("Open Android Bluetooth settings", "Android 블루투스 설정 열기", "Android の Bluetooth 設定を開く", "打开 Android 蓝牙设置", "Abrir ajustes Bluetooth de Android", "Ouvrir les réglages Bluetooth d'Android");
        add("Not supported by this headset", "이 헤드셋은 지원하지 않음", "このヘッドセットは非対応", "此耳机不支持", "No compatible con estos auriculares", "Non pris en charge par ce casque");
        add("Supported · not selectable", "지원 · 앱에서 선택 불가", "対応 · 選択不可", "支持 · 不可选", "Compatible · no seleccionable", "Pris en charge · non sélectionnable");
        add("IN USE", "사용 중", "使用中", "使用中", "EN USO", "UTILISÉ");
        add("UNSUPPORTED", "미지원", "非対応", "不支持", "NO COMPATIBLE", "NON PRIS EN CHARGE");
        add("SWITCH", "전환", "切替", "切换", "CAMBIAR", "BASCULER");
        add("OPTIONS", "옵션", "オプション", "选项", "OPCIONES", "OPTIONS");
        add("INFO", "상세", "情報", "信息", "INFO", "INFO");
        add("Remember my codec", "코덱 기억", "コーデックを記憶", "记住我的编解码器", "Recordar mi códec", "Mémoriser mon codec");
        add("Reapply your last codec on reconnect", "재연결 시 마지막 코덱 자동 적용", "再接続時に最後のコーデックを自動適用", "重新连接时自动应用上次的编解码器", "Reaplica tu último códec al reconectar", "Réapplique le dernier codec à la reconnexion");
        add("One permission is missing", "권한 필요", "権限が1つ不足しています", "缺少一项权限", "Falta un permiso", "Une autorisation manque");
        add("Needs the Nearby devices permission to detect connections.", "연결 감지에 '근처 기기' 권한이 필요합니다.", "接続の検知には「付近のデバイス」の権限が必要です", "检测连接需要“附近的设备”权限", "Requiere el permiso Dispositivos cercanos para detectar conexiones.", "Nécessite l'autorisation Appareils à proximité pour détecter les connexions.");
        add("Allow nearby devices", "권한 허용", "付近のデバイスを許可", "允许附近的设备", "Permitir dispositivos cercanos", "Autoriser les appareils à proximité");
        add("ENABLER", "ENABLER", "ENABLER", "ENABLER", "ENABLER", "ENABLER");
        add("Enabled", "활성화됨", "有効", "已启用", "Activado", "Activé");
        add("On trial", "테스트 중", "お試し中", "试用中", "En prueba", "À l'essai");
        add("Disabled", "비활성화됨", "無効", "已停用", "Desactivado", "Désactivé");
        add("Checking", "확인 중", "確認中", "检查中", "Comprobando", "Vérification");
        add("Checking…", "확인 중…", "確認中…", "检查中…", "Comprobando…", "Vérification…");
        add("Checking…", "확인 중…", "確認中…", "检查中…", "Comprobando…", "Vérification…");
        add("aptX HD, Adaptive, LL and Lossless are available.", "aptX HD, Adaptive, LL, Lossless 사용 가능", "aptX HD・Adaptive・LL・Lossless を使用できます", "可使用 aptX HD、Adaptive、LL 和 Lossless", "aptX HD, Adaptive, LL y Lossless disponibles", "aptX HD, Adaptive, LL et Lossless disponibles");
        add("Testing. Check the sound, then tap Keep enabled. Auto-disables in 15 min.", "테스트 중. 소리를 확인하고 '활성화 유지'를 누르세요. 15분 후 자동 비활성화됩니다.", "テスト中。音を確認して「有効のままにする」を押してください。15分後に自動で無効になります。", "测试中。确认声音后点“保持启用”。15 分钟后自动停用。", "En prueba. Comprueba el sonido y pulsa Mantener activado. Se desactiva solo en 15 min.", "En test. Vérifiez le son puis touchez Garder activé. Désactivation auto dans 15 min.");
        add("Stock Bluetooth. aptX HD, Adaptive, LL and Lossless are hidden.", "기본 블루투스 상태. aptX HD, Adaptive, LL, Lossless는 숨겨져 있습니다.", "標準の Bluetooth です。aptX HD・Adaptive・LL・Lossless は非表示です。", "当前为原厂蓝牙，aptX HD、Adaptive、LL 和 Lossless 已隐藏。", "Bluetooth original. aptX HD, Adaptive, LL y Lossless están ocultos.", "Bluetooth d'origine. aptX HD, Adaptive, LL et Lossless sont masqués.");
        add("Superuser › Bluetooth › turn off \"Umount modules\", then reboot", "Superuser › Bluetooth에서 '모듈 마운트 해제'를 끄고 재부팅하세요", "Superuser › Bluetooth › 「モジュールのアンマウント」をオフにして再起動", "Superuser › Bluetooth › 关闭“卸载模块”，然后重启", "Superuser › Bluetooth › desactiva «Desmontar módulos» y reinicia", "Superuser › Bluetooth › désactivez « Démonter les modules », puis redémarrez");
        add("Turn off module unmounting for Bluetooth in KernelSU, then reboot.", "KernelSU의 Bluetooth 설정에서 모듈 마운트 해제를 끈 뒤 재부팅하세요.", "KernelSU で Bluetooth のモジュールのアンマウントをオフにして再起動してください。", "请在 KernelSU 中关闭蓝牙的模块卸载，然后重启。", "Desactiva el desmontaje de módulos para Bluetooth en KernelSU y reinicia.", "Désactivez le démontage des modules pour le Bluetooth dans KernelSU, puis redémarrez.");
        add("Enabler", "Enabler", "Enabler", "Enabler", "Enabler", "Enabler");
        add("Keep enabled", "활성화 유지", "有効のままにする", "保持启用", "Mantener activado", "Garder activé");
        add("Stays enabled after reboot", "재부팅 후에도 유지됩니다", "再起動後も有効のままです", "重启后仍保持启用", "Se mantiene tras reiniciar", "Reste activé après redémarrage");
        add("Keep the codecs enabled?", "활성화를 유지하시겠습니까?", "有効のまま維持しますか？", "保持启用？", "¿Mantener los códecs activados?", "Garder les codecs activés ?");
        add("Keep only if the sound is fine.", "소리가 정상일 때만 유지하세요.", "音に問題がない場合のみ維持してください", "仅在声音正常时保持", "Mantén solo si el sonido es correcto.", "Ne gardez que si le son est correct.");
        add("Keep", "유지", "維持", "保持", "Mantener", "Garder");
        add("Keeping it enabled", "처리 중", "有効のまま維持中", "正在保持启用", "Manteniéndolo activado", "Maintien de l'activation");
        add("OK:Kept enabled.", "OK:활성화 상태를 유지합니다.", "OK:有効のまま維持します。", "OK:已保持启用。", "OK:Se mantiene activado.", "OK:Activation conservée.");
        add("Disable now", "지금 비활성화", "今すぐ無効にする", "立即停用", "Desactivar ahora", "Désactiver maintenant");
        add("Restore stock now", "기본 상태로 즉시 복원", "標準状態にすぐ戻す", "立即恢复原厂状态", "Restaurar valores originales", "Restaurer l'état d'origine");
        add("Disable", "비활성화", "無効にする", "停用", "Desactivar", "Désactiver");
        add("Restore stock until re-enabled", "다시 활성화할 때까지 기본 상태로 복원", "再度有効にするまで標準状態に戻す", "恢复原厂状态，直到再次启用", "Restaurar valores originales hasta reactivar", "Restaurer l'état d'origine jusqu'à réactivation");
        add("Enable codecs", "활성화", "Enabler を有効にする", "启用 Enabler", "Activar códecs", "Activer les codecs");
        add("Bluetooth reconnects briefly.", "블루투스가 잠시 재연결됩니다", "Bluetooth が一時的に再接続されます", "蓝牙将短暂重连", "Bluetooth se reconecta un momento", "Le Bluetooth se reconnecte brièvement");
        add("Headset", "헤드셋", "ヘッドセット", "耳机", "Auriculares", "Casque");
        add("If something seems wrong", "문제 해결", "うまくいかないとき", "如果出现问题", "Si algo parece fallar", "En cas de problème");
        add("Check again", "상태 새로고침", "再確認", "重新检查", "Comprobar de nuevo", "Revérifier");
        add("Reload module status", "모듈 상태 다시 불러오기", "モジュールの状態を再読み込み", "重新读取模块状态", "Recargar estado del módulo", "Recharger l'état du module");
        add("OK:Updated.", "OK:갱신되었습니다.", "OK:更新しました。", "OK:已更新。", "OK:Actualizado.", "OK:Mis à jour.");
        add("Enable again", "다시 적용", "再度有効にする", "重新启用", "Activar de nuevo", "Réactiver");
        add("Apply again, e.g. after Bluetooth restarts", "블루투스 재시작 후 등 다시 적용", "Bluetooth 再起動後などに再適用", "例如蓝牙重启后重新应用", "Aplicar de nuevo, p. ej. tras reiniciar Bluetooth", "Réappliquer, p. ex. après redémarrage du Bluetooth");
        add("Nothing to show.", "내용 없음", "表示する内容がありません", "无内容", "Nada que mostrar", "Rien à afficher");
        add("About this", "앱 소개", "このアプリについて", "关于本应用", "Sobre esto", "À propos");
        add("What does it do?", "기능 설명", "何をするもの？", "它有什么作用？", "¿Qué hace?", "À quoi ça sert ?");
        add("Unlocks the aptX HD, Adaptive, LL and Lossless codecs that are disabled on Galaxy phones. System files are not modified; Disable or a reboot restores stock.", "갤럭시에서 막혀 있는 aptX HD, Adaptive, LL, Lossless 코덱을 사용할 수 있게 합니다. 시스템 파일은 수정하지 않으며, 비활성화하거나 재부팅하면 원래대로 복원됩니다.", "Galaxy で制限されている aptX HD・Adaptive・LL・Lossless コーデックを使えるようにします。システムファイルは変更されず、無効化または再起動で元に戻ります。", "解锁 Galaxy 手机上被限制的 aptX HD、Adaptive、LL、Lossless 编解码器。不修改系统文件，停用或重启即可恢复。", "Desbloquea los códecs aptX HD, Adaptive, LL y Lossless desactivados en los Galaxy. No modifica archivos del sistema; Desactivar o reiniciar restaura los valores originales.", "Débloque les codecs aptX HD, Adaptive, LL et Lossless désactivés sur les Galaxy. Aucun fichier système n'est modifié ; Désactiver ou redémarrer rétablit l'état d'origine.");
        add("Verified chips", "검증된 칩", "検証済みのチップ", "已验证的芯片", "Chips verificados", "Puces vérifiées");
        add("Verified only on Snapdragon (Qualcomm) Galaxy phones. Exynos models are not verified: a codec may not work.", "Snapdragon(Qualcomm) 계열 갤럭시에서만 검증되었습니다. Exynos 모델은 검증되지 않았으며, 코덱이 동작하지 않을 수 있습니다.", "Snapdragon(Qualcomm)搭載の Galaxy でのみ検証済みです。Exynos モデルは未検証で、コーデックが動作しない場合があります。", "仅在搭载骁龙（Qualcomm）的 Galaxy 手机上验证过。Exynos 机型未经验证，编解码器可能无法工作。", "Verificado solo en Galaxy con Snapdragon (Qualcomm). Los modelos Exynos no están verificados: un códec podría no funcionar.", "Vérifié uniquement sur les Galaxy à Snapdragon (Qualcomm). Les modèles Exynos ne sont pas vérifiés : un codec peut ne pas fonctionner.");
        add("Test reports", "테스트 보고", "テスト報告", "测试反馈", "Informes de prueba", "Rapports de test");
        add("Tried it on another phone? Report the result, success or failure, with the model and firmware. Use Save report.", "다른 기기에서 시험해 보셨나요? 성공 여부와 관계없이 모델과 펌웨어를 함께 알려 주세요. '보고서 저장'을 사용하세요.", "他の端末で試しましたか？成功・失敗にかかわらず、機種名とファームウェアを添えて結果を報告してください。「レポートを保存」を使ってください。", "在其他手机上试过吗？无论成功或失败，请连同机型和固件版本一起反馈。请使用“保存报告”。", "¿Lo probaste en otro teléfono? Informa del resultado, éxito o fallo, con el modelo y el firmware. Usa Guardar informe.", "Essayé sur un autre téléphone ? Signalez le résultat, succès ou échec, avec le modèle et le firmware. Utilisez Enregistrer le rapport.");
        add("Firmware not supported", "펌웨어 미지원", "ファームウェア未対応", "固件不受支持", "Firmware no compatible", "Firmware non pris en charge");
        add("This firmware is not supported yet", "이 펌웨어는 아직 지원되지 않습니다", "このファームウェアにはまだ対応していません", "暂不支持此固件", "Este firmware aún no es compatible", "Ce firmware n'est pas encore pris en charge");
        add("AHALLE could not make its files for the new firmware. Nothing was changed and Bluetooth is in its default state.", "새 펌웨어에 맞는 파일을 만들지 못했습니다. 변경된 내용은 없고 블루투스는 기본 상태입니다.", "新しいファームウェア用のファイルを生成できませんでした。何も変更されず、Bluetooth は標準の状態です。", "无法为新固件生成所需文件。未做任何更改，蓝牙保持默认状态。", "AHALLE no pudo crear sus archivos para el nuevo firmware. No se cambió nada y el Bluetooth está en su estado predeterminado.", "AHALLE n'a pas pu créer ses fichiers pour le nouveau firmware. Rien n'a été modifié et le Bluetooth est à l'état par défaut.");
        add("Install the AHALLE version that supports this firmware when it is released.", "이 펌웨어를 지원하는 AHALLE 버전이 나오면 다시 설치해 주세요.", "このファームウェアに対応した AHALLE が公開されたら再インストールしてください。", "待支持此固件的 AHALLE 版本发布后，请重新安装。", "Instala la versión de AHALLE compatible con este firmware cuando se publique.", "Installez la version d'AHALLE compatible avec ce firmware dès sa sortie.");
        add("Enable the codecs?", "활성화하시겠습니까?", "Enabler を有効にしますか？", "启用 Enabler？", "¿Activar los códecs?", "Activer les codecs ?");
        add("Bluetooth disconnects for a few seconds.", "블루투스가 몇 초간 끊깁니다.", "Bluetooth が数秒間切断されます。", "蓝牙将断开几秒钟。", "Bluetooth se desconecta unos segundos.", "Le Bluetooth se déconnecte quelques secondes.");
        add("Enable", "활성화", "有効にする", "启用", "Activar", "Activer");
        add("Enabling codecs", "활성화 중", "有効化しています", "正在启用", "Activando códecs", "Activation des codecs");
        add("OK:Enabled. Reconnect your headset.", "OK:활성화 완료. 헤드셋을 다시 연결하세요.", "OK:有効にしました。ヘッドセットを再接続してください。", "OK:已启用。请重新连接耳机。", "OK:Activado. Reconecta los auriculares.", "OK:Activé. Reconnectez le casque.");
        add("Disable the codecs?", "비활성화하시겠습니까?", "Enabler を無効にしますか？", "停用 Enabler？", "¿Desactivar los códecs?", "Désactiver les codecs ?");
        add("Bluetooth disconnects for a few seconds. Stock is restored.", "블루투스가 몇 초간 끊기며 기본 상태로 복원됩니다.", "Bluetooth が数秒間切断され、標準状態に戻ります。", "蓝牙将断开几秒钟并恢复原厂状态。", "Bluetooth se desconecta unos segundos y se restauran los valores originales.", "Le Bluetooth se déconnecte quelques secondes et l'état d'origine est rétabli.");
        add("Disabling codecs", "비활성화 중", "無効化しています", "正在停用", "Desactivando códecs", "Désactivation des codecs");
        add("OK:Disabled.", "OK:비활성화 완료.", "OK:無効にしました。", "OK:已停用。", "OK:Desactivado.", "OK:Désactivé.");
        add("Version %s", "버전 %s", "バージョン %s", "版本 %s", "Versión %s", "Version %s");
        add("Credits", "제작자", "クレジット", "致谢", "Créditos", "Crédits");
        add("Based on Shizuka by EmilyTsum.\nAHALLE is a project that works on Galaxy phones as one module, instead of a separate port for each model. Made by EomukP.", "EmilyTsum의 Shizuka를 바탕으로 만들었습니다.\nAHALLE는 기기마다 따로 포팅하는 대신, 하나의 모듈로 갤럭시 기기에 적용되도록 만든 프로젝트입니다. EomukP가 만들었습니다.", "EmilyTsum 氏の Shizuka をベースにしています。\nAHALLE は、機種ごとに個別に移植する代わりに、1 つのモジュールで Galaxy 端末に適用できるようにしたプロジェクトです。EomukP が作りました。", "基于 EmilyTsum 的 Shizuka。\nAHALLE 是一个无需为每款机型单独移植、用一个模块即可适用于 Galaxy 手机的项目。由 EomukP 制作。", "Basado en Shizuka de EmilyTsum.\nAHALLE es un proyecto que funciona en los móviles Galaxy como un único módulo, en lugar de un port distinto para cada modelo. Creado por EomukP.", "Basé sur Shizuka d'EmilyTsum.\nAHALLE est un projet qui fonctionne sur les téléphones Galaxy sous la forme d'un seul module, au lieu d'un portage distinct pour chaque modèle. Créé par EomukP.");
        add("License", "라이선스", "ライセンス", "许可证", "Licencia", "Licence");
        add("GNU General Public License v2.0 only. The source ships with every release.\n\nUnofficial. Not affiliated with Samsung or Qualcomm. aptX is a trademark of Qualcomm Technologies.", "GNU GPL v2.0(only)로 배포되며, 소스 코드는 모든 릴리스에 포함됩니다.\n\n비공식 프로젝트이며 Samsung·Qualcomm과 무관합니다. aptX는 Qualcomm Technologies의 상표입니다.", "GNU General Public License v2.0 のみ。ソースはすべてのリリースに同梱されています。\n\n非公式であり、Samsung や Qualcomm とは関係ありません。aptX は Qualcomm Technologies の商標です。", "仅限 GNU 通用公共许可证 v2.0。每个发行版都附带源代码。\n\n非官方，与三星或高通无关。aptX 是 Qualcomm Technologies 的商标。", "Solo GNU General Public License v2.0. El código fuente se incluye en cada versión.\n\nNo oficial. Sin relación con Samsung ni Qualcomm. aptX es una marca de Qualcomm Technologies.", "GNU General Public License v2.0 uniquement. Le code source est fourni avec chaque version.\n\nNon officiel. Sans lien avec Samsung ou Qualcomm. aptX est une marque de Qualcomm Technologies.");
        add("Bluetooth rejected it, so stock was restored. Retry; if it keeps failing, reboot.", "블루투스가 적용을 거부해 원래 상태로 복구했습니다. 다시 시도하고, 계속 실패하면 재부팅하세요.", "Bluetooth が適用を拒否したため元に戻しました。再試行し、失敗が続く場合は再起動してください。", "蓝牙拒绝了应用，已恢复原状。请重试；若持续失败请重启。", "Bluetooth lo rechazó y se restauraron los valores originales. Reintenta; si sigue fallando, reinicia.", "Le Bluetooth l'a refusé, l'état d'origine a été rétabli. Réessayez ; si cela persiste, redémarrez.");
    }
}
