"""Check the RemoteViews layout contract for all six Recordly widgets."""
import xml.etree.ElementTree as ET
from pathlib import Path

res = Path(__file__).resolve().parents[1] / 'app/src/main/res'
android = '{http://schemas.android.com/apk/res/android}'
for kind, cells in {
    'switch': 'prev profile next rec',
    'pin': 'pin',
    'board': 'slot0 slot1 slot2 slot3',
    'control': 'profile elapsed level pause mark rec',
    'video': 'v_back v_front v_pause v_mark',
    'custom': 'slot0 slot1 slot2 slot3 slot4',
    'custom_switch': 'slot0 slot1 slot2 slot3 slot4 prev profile next qaction',
    'hub': 'h_audio h_back h_front h_pause prev profile next',
}.items():
    provider = ET.parse(res / f'xml/widget_{kind}.xml').getroot()
    assert provider.get(android + 'initialLayout') == f'@layout/widget_{kind}'
    rows = int(provider.get(android + 'targetCellHeight'))
    assert provider.get(android + 'minResizeHeight') == f'{32 * rows}dp'
    root = ET.parse(res / f'layout/widget_{kind}.xml').getroot()
    assert root.tag == 'FrameLayout'
    bg_root, rows_container = root
    assert bg_root.tag == 'ImageView' and bg_root.get(android + 'id') == '@+id/bg_root'
    assert rows_container.tag == 'LinearLayout' and rows_container.get(android + 'id') == '@+id/widget_rows'
    assert len(rows_container) == rows
    assert len(list(rows_container.iter('FrameLayout'))) == len(cells.split())
    for name, frame in zip(cells.split(), rows_container.iter('FrameLayout')):
        assert frame.get(android + 'id') == f'@+id/cell_{name}'
        image, border, label = frame
        assert image.tag == 'ImageView' and image.get(android + 'id') == f'@+id/bg_{name}'
        assert border.tag == 'ImageView' and border.get(android + 'id') == f'@+id/bd_{name}'
        assert label.tag == 'TextView' and label.get(android + 'id') == f'@+id/w_{name}'
        assert label.get(android + 'layout_height') == 'match_parent'
    print(kind, 'passed')
