<p align="center"><img src="desktop/public/filnio-mark.svg" width="76" alt=""></p>

# FILNIO

写真や資料をタブで見比べる。外出先では、Google DriveやNASから本や音楽を開く。FILNIOは、端末内のファイルとネットワーク上の保存先を扱うファイルマネージャーです。

[公式サイト](https://filnio.tomico.me/) · [アプリのダウンロード](https://filnio.tomico.me/#download) · [リリースノート](RELEASES.md) · [ライセンス](LICENSE)

| 環境 | 入手方法 | 確認範囲 |
| --- | --- | --- |
| Windows x64 | 公式サイトでZIPを取得し、展開してFILNIO.exeを開きます。 | Windows 11で確認。発行元の電子署名はありません。 |
| macOS 13以降 | 下記のコマンドで標準版を作ります。 | Apple Silicon搭載のmacOS 26.7.3で確認。Intel実機は未確認です。 |
| macOS 11・12 | 同じコマンドで互換版を作ります。 | 11.7.11と12を対象にしています。両OSの実機では未確認です。 |
| Android 8.0以降 | 公式サイトからAPKを取得できます。 | 開発用APKとは署名が異なります。アプリを削除する前にデータを保全してください。 |

## Macで使う

AppleのCommand Line ToolsまたはXcodeとインターネット接続が必要です。ツールが入っていない場合はターミナルで `xcode-select --install` を実行し、インストールを完了してください。

```sh
git clone --depth 1 --branch v0.6.3 https://github.com/tomicodev/filnio-app.git FILNIO
cd FILNIO
sh desktop/scripts/build-local-mac.sh
```

すでにこの版のソースを取得した場合は、フォルダー内で最後の1行を実行します。ビルドが完了するとアプリのパスが表示されます。Finderで `desktop/release` を開き、新しく作成されたフォルダー内のアプリを開いてください。再ビルド時は別のフォルダーに保存されます。既存のFILNIOは終了してから起動してください。以前の設定を共有する場合があります。

- 標準版は使用中のCPU向けに作成します。Apple Siliconではネイティブのターミナルを使います。
- 互換版は同じMac上でローカルサービスを起動し、FirefoxやSafariに画面を表示します。アドレスは共有しないでください。終了にはサイドバーの「互換版を終了」を使います。接続パスワードの保存、Finderからのドラッグ、ゴミ箱、NASの自動マウントなどに制限があります。

ビルドは検証用のハッシュを固定したNode.js 22.24.0を一時取得します。標準版ではGo 1.26.12、Electron、固定したrcloneのソースなども取得します。事前にNode.jsやGoをインストールする必要はありません。スクリプトと取得元を確認してから実行してください。生成物は手元のMac用のアドホック署名です。AppleのDeveloper ID署名や公証はありません。警告が出たら起動を中止し、[Appleの説明](https://support.apple.com/ja-jp/102445)を確認してください。

## Windowsでビルドする

Windows x64、Node.js 24、npmを用意し、このフォルダーでPowerShellを開きます。

```powershell
Set-Location .\desktop
npm.cmd run dist:win
```

実行ファイルは `desktop\release` に出力されます。WindowsのNAS管理用の外部エンジンは含みません。

## Androidでビルドする

JDK 21、Gradle 8.13、Android SDKが必要です。[Androidの手順](android/README.md)に環境設定、テスト、第三者ライセンスの確認方法があります。公式版の署名鍵は含みません。

## ファイルを安全に扱うために

ネットワーク上の保存先は、必要なフォルダーだけに権限を絞ってください。書き込みを許可する前に、テスト用フォルダーでコピーと読み戻しを確認してください。重要なファイルを移動・削除する前にはバックアップを用意してください。

不具合の報告には、OS、FILNIOのバージョン、再現手順、期待した動作を添えてください。認証情報や実際の接続先、個人のファイルは掲載しないでください。

## ライセンス

© 2026 TOMICO. FILNIOの独自コードには [Mozilla Public License 2.0](LICENSE) を適用します。第三者の著作物とブランド素材の扱いは [NOTICE.md](NOTICE.md) をご確認ください。
