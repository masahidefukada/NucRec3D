# NucRec3D v2.6.3

- MacPython/NucRec3D_ver2_6_3_Mac.ijm：Mac統合マクロ
- Windows/NucRec3D_ver2_6_3_Windows.ijm：Windows統合マクロ
- Plugin/NucRec3D_-2.6.3.jar：Mac/Windows共通plugin
- Plugin_Source：plugin・exporterの作成元
- Validation：今回の最小限の確認記録

## 共通の操作
最初にSingle file／Batch folderを選択します。画像のスケールをメタデータから読み取り、欠落時は入力を求めます。解析前に確認・修正できます。
途中画像の表示と工程PNG保存は任意のQC補助で、初期OFFです。解析結果や計測値を変更しません。
出力先が空欄なら入力の隣に新しいフォルダを作ります。NucRec3D_Single_yyyyMMdd_HHmm／NucRec3D_Batch_yyyyMMdd_HHmm形式。同じ分は_002等を付けます。
最終出力はResults内のNucRec3D_ファイル、内部の再開用データは.workです。元画像は変更しません。
バッチは指定フォルダ直下の画像だけを処理します。GTを入力フォルダへ混ぜないでください。

## plugin
Fiji/pluginsに共通JARを入れ、同じNucRec3D pluginの旧JARを別フォルダへ退避してFijiを再起動してください。同じpluginの複数版をplugins内に置かないでください。
Plugins > NucRec3D > NucRec3D - 3D Nuclear Quantificationから起動します。OSに応じて同梱マクロを呼ぶため、single/batchともmacroと同じ動作です。
保存済みラベルからのuint32 OME-TIFFや形状CSVなどの追加出力は、別メニュー「NucRec3D - Export Existing Labels」に保持しています。これは再検出しません。

## 依存環境・版
WindowsはFiji StarDist/CSBDeep、Macは設定済みPython StarDist Bridgeを検出に使用します。その他はFiji内です。Windowsは短いローカルパスへ展開すると扱いやすくなります。
論文で評価した解析方法・固定条件を使用する完成版です。配布・操作・保存ファイルの版表記はv2.6.3に統一しています。

## 今回の確認範囲
16×256×256の小画像で、各OSのmacroをsingleで1回、pluginを手動スケール入力の1画像batchで1回：合計4回の新規解析。
同じOSのmacro/pluginで核マスク・計測値・最終PNGが一致し、従来の同OS核マスクとも完全一致しました。Windows pluginでQC表示・保存も確認しました。
全形式・大型画像・全機能の検証ではありません。完成版として採用しています。
公開GTの最終確認キットはDevelopment/NucRec3D/Validation_Kits/Publication_Reference_v1_20261126にあります。
