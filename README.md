# Godanist

GODAN 配列を中心とした、Android 向けの完全オフライン日本語・英語入力キーボード（IME）です。
*A fully offline Japanese & English IME for Android featuring GODAN layouts, powered by Mozc + SudachiDict.*

---

## 主な特徴

### キーボード配列
- **日本語**:
  - **GODAN+（拡張）** / **GODAN（オリジナル）**
  - **12キーフリック**
  - **ローマ字（QWERTY）**
- **英語**:
  - **QWERTY**
  - **12キーフリック**
- **共通補助レイヤー**: テンキー、記号・絵文字、クリップボード履歴

### 高精度な日本語変換と辞書機能
- **Mozc＋ SudachiDict** によるネイティブ日本語変換・次単語予測
- 複数ユーザー辞書対応（単語の登録・編集、TSV インポート / エクスポート）
- 英単語予測と学習履歴管理

### 入力補助・プライバシー保護
- **完全オフライン設計**: `INTERNET` 権限なし、`android:allowBackup="false"`
- **クリップボード履歴**: ピン留め、保存期間設定（オフ／1時間／3時間／24時間／3日／7日／再起動まで／無期限）、Android 13+ 機密クリップ（`EXTRA_IS_SENSITIVE`）除外
- **認証コード（OTP）候補表示**: 任意の通知アクセス許可により、通知内のワンタイムコードをメモリ上に一時抽出して候補表示
- **インライン自動入力対応**: Android 11+ パスワードマネージャーのインライン候補表示に対応
- **シークレットモード**: ツールバーからワンタップで一時的に学習・履歴記録を停止（パスワード欄は自動保護）

### 操作性とカスタマイズ
- **片手モード**: 左右切替、拡大率調整（75%〜92%）、空きスペースへの操作パネル配置
- **テーマとフォント**: Material You（ダイナミックカラー）／システム設定／ライト／ダーク、フォント切替（Godanist デフォルト / システム標準）
- **ライブプレビュー付き設定画面**: 試し打ち欄とリアルタイムプレビューを見ながら配列・テーマ・フォント・キー枠表示・高さを調整可能

---

## ダウンロード・インストール

[GitHub Releases](https://github.com/sunium-ion/godanist/releases) から署名済み APK をダウンロードしてインストールできます。

1. Releases から最新の `godanist-v*.apk` をダウンロードしてインストール
2. Android の「設定 → システム → キーボード（言語と入力）」で **Godanist** を有効化
3. 入力方法の切替から **Godanist** を選択

> 現在 `v0.1.x` は初期公開版です。不具合やご要望は [GitHub Issues](https://github.com/sunium-ion/godanist/issues) までお寄せください。

---

## プライバシーポリシー

データの取り扱いと権限の詳細は [PRIVACY_POLICY.md](PRIVACY_POLICY.md) をご覧ください。

---

## 動作環境

- **OS**: Android 8.0（API 26）以上
- **対応 ABI**: `arm64-v8a`, `x86_64`

---

## ビルド方法

### 1. Mozc ネイティブライブラリと辞書のビルド（初回のみ）

```bash
bash tools/mozc/build_mozc_android.sh
```

### 2. Android アプリのビルドとテスト

```bash
# ユニットテスト
./gradlew :godan_keyboard:testDebugUnitTest :app:testDebugUnitTest

# Debug APK
./gradlew assembleDebug

# Release APK (R8 / ProGuard 有効)
./gradlew assembleRelease
```

> Release APK に署名する場合は、環境変数または `local.properties` に `RELEASE_STORE_FILE` / `RELEASE_STORE_PASSWORD` / `RELEASE_KEY_ALIAS` / `RELEASE_KEY_PASSWORD` を設定してください（未設定時は未署名 APK を生成します）。

---

## ライセンスとサードパーティ表記

- 本リポジトリのコードは [MIT License](LICENSE) のもとで公開されています。
- 組み込みのオープンソースコンポーネント（Mozc、SudachiDict、Protocol Buffers、AndroidX 等）については [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) をご参照ください。
