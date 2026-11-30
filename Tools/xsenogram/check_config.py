"""Check the application's package separately from the shared Java namespace."""
from pathlib import Path
import json,re
root=Path(__file__).resolve().parents[2]
props=(root/'gradle.properties').read_text()
package=re.search(r'^APP_PACKAGE=(.+)$',props,re.M)[1].strip()
app=(root/'TMessagesProj_AppStandalone/build.gradle').read_text()
assert package=='org.xsenogram.messenger'
assert re.findall(r'applicationIdSuffix\s+"([^"]*)"',app)==['','']
for module,expected in [('TMessagesProj_AppStandalone',package),('TMessagesProj','org.telegram.messenger')]:
 data=json.loads((root/module/'google-services.json').read_text())
 assert expected in [c['client_info']['android_client_info']['package_name'] for c in data['client']],module+' has no client for '+expected
native=(root/'TMessagesProj/jni/tgnet/ConnectionsManager.cpp').read_text();a=native.index('void ConnectionsManager::initDatacenters()');b=native.index('\nvoid ',a+5)
addresses=re.findall(r'addAddressAndPort\("([^"]+)",\s*(\d+)',native[a:b]);assert len(addresses)>=5
assert all(ip in ('31.77.129.33','::ffff:31.77.129.33') and port=='2398' for ip,port in addresses)
print('Android app package, shared namespace, Google resources and private endpoints passed')
