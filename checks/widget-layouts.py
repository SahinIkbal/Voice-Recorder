"""Check the RemoteViews layout contract for all four profile widgets."""
import xml.etree.ElementTree as ET
from pathlib import Path

res = Path(__file__).resolve().parents[1] / 'app/src/main/res'
android = '{http://schemas.android.com/apk/res/android}'
for kind, cells in {
    'switch': 'prev profile next rec',
    'pin': 'pin',
    'board': 'slot0 slot1 slot2 slot3',
    'control': 'profile elapsed level pause mark rec',
}.items():
    provider = ET.parse(res / f'xml/widget_{kind}.xml').getroot()
    assert provider.get(android + 'initialLayout') == f'@layout/widget_{kind}'
    rows = int(provider.get(android + 'targetCellHeight'))
    assert provider.get(android + 'minResizeHeight') == f'{32 * rows}dp'
    tree = ET.parse(res / f'layout/widget_{kind}.xml').getroot()
    assert len(tree) == rows
    assert len(list(tree.iter('FrameLayout'))) == len(cells.split())
    for name, frame in zip(cells.split(), tree.iter('FrameLayout')):
        image, label = frame
        assert image.tag == 'ImageView' and image.get(android + 'id') == f'@+id/bg_{name}'
        assert label.tag == 'TextView' and label.get(android + 'id') == f'@+id/w_{name}'
        assert label.get(android + 'layout_height') == 'match_parent'
    print(kind, 'passed')
