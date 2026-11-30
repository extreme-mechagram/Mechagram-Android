"""Prepare the pinned Android 12.10.6 client for the private Xsenogram server."""
from pathlib import Path
import hashlib, json, re, shutil
ROOT=Path(__file__).resolve().parents[2]
TOOLS=Path(__file__).resolve().parent
IP='31.77.129.33';PORT=2398;PACKAGE='org.xsenogram.messenger'
KEY=(TOOLS/'server-rsa.pub').read_text().strip()+'\n'

def edit(name,fn):
 p=ROOT/name;s=p.read_text(encoding='utf-8-sig');v=fn(s);assert v!=s,name+' was not patched';p.write_text(v,encoding='utf-8')
def replace(s,old,new,count=1):
 assert s.count(old)>=count,old[:100];return s.replace(old,new,count)

def network(s):
 a=s.index('void ConnectionsManager::initDatacenters()');b=s.index('\nvoid ',a+5)
 part=s[a:b]
 part,n=re.subn(r'addAddressAndPort\("[^"]+",\s*\d+,\s*([01]),\s*""\)',lambda m:'addAddressAndPort('+json.dumps(IP if m[1]=='0' else '::ffff:'+IP)+', '+str(PORT)+', '+m[1]+', "")',part)
 assert n>=5
 return s[:a]+part+s[b:]
edit('TMessagesProj/jni/tgnet/ConnectionsManager.cpp',network)
def handshake(s):
 s,n=re.subn(r'serverPublicKeys\.emplace_back\(.*?\);',lambda _: 'serverPublicKeys.emplace_back('+json.dumps(KEY)+');',s,flags=re.S);assert n>0
 s,n=re.subn(r'serverPublicKeysFingerprints\.push_back\(0x[0-9a-fA-F]+\);','serverPublicKeysFingerprints.push_back(0x9dbe5a4c45febeff);',s);assert n>0
 return s
edit('TMessagesProj/jni/tgnet/Handshake.cpp',handshake)
def buildvars(s):
 for old,new in [('DEBUG_VERSION = BuildConfig.DEBUG_VERSION','DEBUG_VERSION = false'),('LOGS_ENABLED = BuildConfig.DEBUG_VERSION','LOGS_ENABLED = false'),('CHECK_UPDATES = true','CHECK_UPDATES = false'),('public class BuildVars {','public class BuildVars {\n    public static boolean XSENOGRAM_SERVER = true;')]:s=replace(s,old,new)
 return s
edit('TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java',buildvars)
edit('TMessagesProj/src/main/java/org/telegram/tgnet/ConnectionsManager.java',lambda s:replace(s,'public static void onRequestNewServerIpAndPort(final int second, final int currentAccount) {','public static void onRequestNewServerIpAndPort(final int second, final int currentAccount) {\n        if (org.telegram.messenger.BuildVars.XSENOGRAM_SERVER) return;'))
def profile(s):
 pattern=r'if \(ApplicationLoader\.isBetaBuild\(\).*?\{\s*tonRow = rowCount\+\+;\s*\}'
 s,n=re.subn(pattern,'tonRow = rowCount++;',s,count=1);assert n==1
 return replace(s,'getString(R.string.MyTON)','"Кошелёк GRAM"')
edit('TMessagesProj/src/main/java/org/telegram/ui/ProfileActivity.java',profile)
def wallet(s):
 a=s.index('configureHeader(getString(R.string.TONBalanceTitle)');b=s.index('aboveTitleView, null);',a)+len('aboveTitleView, null);')
 s=s[:a]+'configureHeader("Кошелёк GRAM", "Баланс и история операций вашего аккаунта Xsenogram", aboveTitleView, null);'+s[b:]
 s=replace(s,'return ApplicationLoader.isStandaloneBuild() || BuildVars.isBetaApp() || BuildVars.isHuaweiStoreApp();','return true;')
 # Root buttons use the native exchange and transfer confirmation flow.
 s=replace(s,'ssb.append(getString(R.string.TonTopUp));','ssb.append("Купить GRAM");')
 s=replace(s,'ssb.append(getString(R.string.TonStats));','ssb.append("Перевести");')
 s=replace(s,'presentFragment(new BotStarsActivity(BotStarsActivity.TYPE_TON, getUserConfig().getClientUserId()));','GramTransferDialog.show(this);')
 s=s.replace('Browser.openUrlInSystemBrowser(getContext(), getString(R.string.TopUpViaFragmentLink));','{ BaseFragment target = LaunchActivity.getSafeLastFragment(); if (target != null) MessagesController.getInstance(currentAccount).openByUserName("crypto_bot", target, 0); }')
 a=s.index('        final double dollars = balance.amount');b=s.index('\n    }',a)
 s=s[:a]+'''        starBalanceTitleView.setText("Ваш баланс GRAM");
        updateButtonsLayouts(true, false);'''+s[b:]
 s=s.replace('LocaleController.getString(R.string.YourTonBalance)','"Ваш баланс GRAM"')
 s=replace(s,'public void onResume() {\n        super.onResume();','public void onResume() {\n        super.onResume();\n        StarsController.getTonInstance(currentAccount).invalidateBalance();\n        StarsController.getTonInstance(currentAccount).invalidateTransactions(true);')
 return s
edit('TMessagesProj/src/main/java/org/telegram/ui/TON/TONIntroActivity.java',wallet)
for src,dst in [('GramAmount.java','TMessagesProj/src/main/java/org/telegram/messenger/GramAmount.java'),('GramTransferDialog.java','TMessagesProj/src/main/java/org/telegram/ui/TON/GramTransferDialog.java')]:
 (ROOT/dst).write_text((TOOLS/src).read_text(encoding='utf-8-sig'),encoding='utf-8')
# Branding remains available even before the server language pack is loaded.
for p in (ROOT/'TMessagesProj/src/main/res').glob('values*/strings.xml'):
 s=p.read_text(encoding="utf-8");s=re.sub(r'(<string name="AppName"[^>]*>).*?(</string>)',r'\g<1>Xsenogram\2',s)
 s=re.sub(r'(<string name="MyTON"[^>]*>).*?(</string>)',r'\g<1>GRAM Wallet\2',s)
 p.write_text(s,encoding="utf-8")
edit('gradle.properties',lambda s:replace(replace(replace(s,'APP_PACKAGE=org.telegram.messenger','APP_PACKAGE='+PACKAGE),'APP_VERSION_CODE=7112','APP_VERSION_CODE=7113'),'APP_VERSION_NAME=12.10.6','APP_VERSION_NAME=12.10.6-Xsenogram-2026.11.30'))
# Both common phone ABIs, without an unnecessary four-architecture native build.
edit('TMessagesProj_AppStandalone/build.gradle',lambda s:replace(replace(replace(s,'abiFilters "armeabi-v7a", "arm64-v8a", "x86", "x86_64"','abiFilters "armeabi-v7a", "arm64-v8a"'),'debuggable true','debuggable false'),'jniDebuggable true','jniDebuggable false') if 'jniDebuggable true' in s else replace(replace(s,'abiFilters "armeabi-v7a", "arm64-v8a", "x86", "x86_64"','abiFilters "armeabi-v7a", "arm64-v8a"'),'debuggable true','debuggable false'))
edit('TMessagesProj_AppStandalone/build.gradle',lambda s:replace(s,'applicationIdSuffix ".web"','applicationIdSuffix ""',2))
edit('TMessagesProj/build.gradle',lambda s:replace(s,'    defaultConfig {','    defaultConfig {\n        ndk { abiFilters "armeabi-v7a", "arm64-v8a" }'))
for name in ('TMessagesProj/build.gradle','TMessagesProj_AppStandalone/build.gradle'):
 edit(name,lambda text:replace(text,"arguments '-DANDROID_STL=c++_static', '-DANDROID_PLATFORM=android-21'","arguments '-DANDROID_STL=c++_static', '-DANDROID_PLATFORM=android-21', '-DCMAKE_C_COMPILER_LAUNCHER=ccache', '-DCMAKE_CXX_COMPILER_LAUNCHER=ccache'"))
# Compile the Firebase resource references with a private-fork placeholder rather
# than sending registration traffic to the official Telegram Firebase project.
for p in ROOT.glob('*/google-services.json'):
 data={'project_info':{'project_number':'100000000000','project_id':'xsenogram-private'},'client':[{'client_info':{'mobilesdk_app_id':'1:100000000000:android:0000000000000000000000','android_client_info':{'package_name':PACKAGE}},'api_key':[{'current_key':'AIzaSy'+'0'*33}],'services':{'appinvite_service':{'other_platform_oauth_client':[]}}}],'configuration_version':'1'}
 if p.parent.name=='TMessagesProj':
  data['client'][0]['client_info']['android_client_info']['package_name']='org.telegram.messenger'
 p.write_text(json.dumps(data),encoding="utf-8")
(TOOLS/'build-info.json').write_text(json.dumps({'name':'Xsenogram','package':PACKAGE,'version':'12.10.6-Xsenogram-2026.11.30','server':IP,'port':PORT,'rsa_fingerprint':'9dbe5a4c45febeff','currency':'internal GRAM','wallet':'native TON ledger projection, bot-confirmed transfers','abis':['arm64-v8a','armeabi-v7a']},indent=2))
print('Xsenogram server, wallet and phone ABIs configured')
