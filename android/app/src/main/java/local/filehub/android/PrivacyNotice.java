package local.filehub.android;

/** Offline explanation. Keep both languages aligned with the connection editor and export flow. */
final class PrivacyNotice {
    private PrivacyNotice() {}

    static String text(boolean japanese) {
        if (japanese) {
            return "FILNIO（TOMICO）\n\n"
                + "ファイルと権限\n"
                + "一覧の表示、検索、編集、再生、転送のためにファイル名、場所、内容などを使います。"
                + "「全ファイルアクセス」を許可すると、端末で扱えるファイルの範囲が広がります。"
                + "権限はAndroidの設定から変更できます。\n\n"
                + "端末に残る情報\n"
                + "保存したサーバー接続情報はアプリ内で暗号化します。履歴、表示用の画像、読書や再生の位置も端末に残ります。"
                + "再生中は通知やロック画面にファイル名が表示される場合があります。\n\n"
                + "接続先の書き出し\n"
                + "共有ストレージの FILNIO/servers.txt は、編集画面で保存するか、書き出しを確認したときだけ更新します。"
                + "接続名、ホスト、ポート、ユーザー名、開始フォルダーは他のアプリから読める場合があります。"
                + "書き出しに保存済みのパスワードや秘密鍵は含めません。コメントにも秘密情報を記入しないでください。\n\n"
                + "通信と共有\n"
                + "Driveなどの文書プロバイダーや指定したNAS・サーバーとは、一覧やプレビューの取得時にも通信します。"
                + "共有したファイルは選んだアプリに渡ります。FTPやHTTPは通信が暗号化されません。"
                + "文書に含まれる外部画像の読み込みでも通信する場合があります。\n\n"
                + "データの削除\n"
                + "接続先は「保存済みリモート」、一時ファイルは「キャッシュ」から削除できます。"
                + "Androidの設定でアプリのストレージを消去すると、設定や未退避のアプリ内データも失われます。"
                + "旧版で作成した servers.txt、共有したファイル、NASやクラウドのデータは保存先で別途管理してください。\n\n"
                + "お問い合わせ　https://tomico.me/";
        }
        return "FILNIO by TOMICO\n\n"
            + "Files and permissions\n"
            + "FILNIO uses file names, locations and content to browse, search, edit, play and transfer files. "
            + "All-files access lets the app work with more files on your device. Change permissions in Android settings.\n\n"
            + "Stored on this device\n"
            + "FILNIO encrypts saved server connections in the app. It also keeps history, cached images and reading or playback positions. "
            + "File names may appear in notifications or on the lock screen during playback.\n\n"
            + "Connection exports\n"
            + "FILNIO updates FILNIO/servers.txt in shared storage only when you confirm an editor save or an export. "
            + "Other apps may read connection names, hosts, ports, usernames and starting folders. Exports omit saved passwords "
            + "and private keys. Keep secrets out of comments too.\n\n"
            + "Network and sharing\n"
            + "Listing and previewing files can contact a document provider such as Drive, your NAS or your chosen server. "
            + "Sharing passes files to the app you choose. FTP and HTTP are unencrypted. Documents can load external images.\n\n"
            + "Removing data\n"
            + "Remove accounts under Saved remote connections and temporary files under Cache. Clearing app storage in Android "
            + "settings also removes settings and unsaved app data. Manage older servers.txt files, shared copies, NAS and cloud "
            + "files separately at their locations.\n\n"
            + "Contact    https://tomico.me/";
    }
}
