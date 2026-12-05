#!/system/bin/sh
# Magisk / KernelSU installer hooks. The zip carries module.apk (the same APK
# that is the LSPosed module); installing it here means the user never has to
# sideload the APK separately.
SKIPUNZIP=0

ui_print "- Syskil 1.0.0"
ui_print "- 正在安装模块与 APK"

# The manager normally unpacks everything; do it explicitly so the APK lands
# where the boot script expects it even if the manager skipped extraction.
if [ ! -f "$MODPATH/module.apk" ]; then
  unzip -o "$ZIPFILE" 'module.apk' -d "$MODPATH" >&2
fi

cat > "$MODPATH/uninstall.sh" <<'UNINSTALL'
#!/system/bin/sh
# Remove the app that came with the module. Data of user rules is left alone.
rm -f "/data/local/tmp/syskil/rules.bin" \
      "/data/local/tmp/syskil/scope.list" 2>/dev/null
UNINSTALL
chmod 0755 "$MODPATH/uninstall.sh"

# Install/update the APK. Piping through `pm` from a root shell installs it as
# a system-side package for the current user.
ui_print "- 安装 Syskil APK"
if pm install -r -g -i com.android.vending "$MODPATH/module.apk" >/dev/null 2>&1; then
  ui_print "- APK 已安装（会出现在桌面）"
else
  ui_print "! 自动安装 APK 失败"
  ui_print "! 请手动安装模块目录里的 module.apk"
fi

ui_print "- 完成。重启后在 LSPosed 管理器里启用 Syskil，并勾选要管控的应用"
