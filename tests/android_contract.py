"""Run with python -B tests/android_contract.py PATH_TO_GDS_MOBILE (Django 5.2)."""
import os
import re
import secrets
import sys
import tempfile
from pathlib import Path
from xml.etree import ElementTree as ET

android = Path(__file__).resolve().parents[1] / 'app/src'
web = Path(sys.argv[1]).resolve()
sys.path.insert(0, str(web))
os.environ.update(DJANGO_SETTINGS_MODULE='mysite.settings', SECRET_KEY=secrets.token_urlsafe(64))
from django.conf import settings
settings.DATABASES = {'default': {'ENGINE': 'django.db.backends.sqlite3', 'NAME': ':memory:'}}
settings.ALLOWED_HOSTS = ['testserver']
settings.PASSWORD_HASHERS = ['django.contrib.auth.hashers.MD5PasswordHasher']
import django
django.setup()

from django.core.management import call_command
from django.urls import resolve
from django.core.files.base import ContentFile
from django.core.files.storage import default_storage
from django.test import Client
from django.contrib.auth import get_user_model
from dashboard.models import Report, ReportPhoto, Notification, ReportGPSPing
from django.utils.timezone import now

for variant in ('main', 'debug'):
    cfg = ET.parse(android / variant / 'res/xml/network_security_config.xml')
    domain = cfg.find('domain-config')
    assert domain.findtext('domain') == '10.255.100.34'
    assert domain.get('cleartextTrafficPermitted') == 'false'
    assert domain.find("trust-anchors/certificates[@src='@raw/gds_ca']") is not None
    if variant == 'main':
        assert cfg.find('base-config').get('cleartextTrafficPermitted') == 'false'
assert (android / 'main/res/raw/gds_ca.crt').is_file()
source = (android / 'main/java/com/gds/movil/Data.kt').read_text(encoding='utf8')
routes = re.findall(r'@(GET|POST|PUT|PATCH|DELETE)\("([^"]+)"', source)
base = '/api/mobile/v1/'
for method, path in routes:
    resolve(base + re.sub(r'\{[^}]+\}', '1', path))
print(len(routes), 'Retrofit paths resolved')
call_command('migrate', interactive=False, verbosity=0)
client = Client()
def login(name, role):
    password = secrets.token_urlsafe()
    user = get_user_model().objects.create_user(username=name, email=name+'@example.test',
        name=name, role=role, password=password)
    response = client.post(base+'auth/login/', {'username':name,'password':password},
                           content_type='application/json', secure=True)
    assert response.status_code == 200, response.status_code
    return user, dict(secure=True, HTTP_AUTHORIZATION='Bearer '+response.json()['access_token'])

with tempfile.TemporaryDirectory() as tmp:
    settings.MEDIA_ROOT = tmp
    admin, auth = login('boss','admin')
    tech, assigned = login('ana','tecnicos')
    _, other = login('bob','tecnicos')
    report = Report.objects.create(cliente='Test', tecnicos='ana', status='en_progreso')
    ReportGPSPing.objects.create(report=report, user=tech, lat=19, lng=-97, captured_at=now())
    path = default_storage.save('photo.jpg', ContentFile(b'test-image'))
    photo = ReportPhoto.objects.create(report=report, user=tech, path=path)
    assert client.get(base+'monitoreo/', secure=True).status_code == 401
    assert client.get(base+'monitoreo/', **assigned).status_code == 403
    rows = client.get(base+'monitoreo/', **auth).json()['results']
    assert rows[0]['last_ping']['user__name'] == 'ana'
    url = base+f'reportes/{report.pk}/'
    data = client.get(url+'monitor/', **auth).json()
    assert data['photos'][0]['id'] == photo.pk and data['points']
    assert {'visits','materials','dest_lat','dest_lng'} <= data.keys()
    photo_url = url+f'fotos/{photo.pk}/'
    assert client.get(photo_url, **other).status_code == 404
    response = client.get(photo_url, **assigned)
    assert b''.join(response.streaming_content) == b'test-image'
    response.close()
    Notification.objects.create(recipient=tech,actor=admin,title='Test')
    feed = client.get(base+'notifications/?unread_only=1&limit=20', **assigned).json()
    item = feed['notifications'][0]
    assert item['actor']['name'] == 'boss' and item['title'] == 'Test'
    assert not client.get(base+'notifications/', {'after':item['id']}, **assigned).json()['notifications']
    print('OK: TLS configuration, authentication, monitoring, GPS, photos, permissions, notifications')
