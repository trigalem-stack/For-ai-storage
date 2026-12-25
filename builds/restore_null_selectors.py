"""Rebuild APK but take the 13 @null-selector binary XMLs byte-for-byte from the original base.apk.
Usage: restore_null_selectors.py built.apk original.apk out.apk"""
import sys, zipfile
NAMES = ["res/drawable/abc_item_background_holo_dark.xml","res/drawable/abc_seekbar_track_material.xml",
 "res/drawable/abc_item_background_holo_light.xml","res/drawable/abc_list_selector_background_transition_holo_dark.xml",
 "res/drawable/abc_textfield_search_material.xml","res/drawable/abc_btn_check_material.xml",
 "res/drawable/abc_list_selector_background_transition_holo_light.xml","res/drawable/abc_switch_thumb_material.xml",
 "res/drawable/abc_list_selector_holo_dark.xml","res/drawable/abc_spinner_textfield_background_material.xml",
 "res/drawable/abc_list_selector_holo_light.xml","res/drawable/abc_btn_radio_material.xml",
 "res/drawable/abc_tab_indicator_material.xml"]
built, orig, out = sys.argv[1:4]
with zipfile.ZipFile(orig) as zo:
    repl = {n: zo.read(n) for n in NAMES}
with zipfile.ZipFile(built) as zb, zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as zout:
    done = set()
    for info in zb.infolist():
        data = repl[info.filename] if info.filename in repl else zb.read(info.filename)
        if info.filename in repl: done.add(info.filename)
        zi = zipfile.ZipInfo(info.filename, date_time=(1980,1,1,0,0,0))
        zi.compress_type = info.compress_type if info.compress_type == zipfile.ZIP_STORED else zipfile.ZIP_DEFLATED
        zout.writestr(zi, data)
    missing = set(NAMES) - done
    assert not missing, missing
print('restored', len(done), 'selectors')
