#!/usr/bin/env python3
"""Compile pure Java contracts and run them on the host JVM. No Android device used."""
import os,pathlib,shutil,subprocess,sys
root=pathlib.Path(__file__).resolve().parents[1]
java_home=os.environ.get('THUIS_JAVA_HOME') or os.environ.get('JAVA_HOME')
if not java_home:
 candidates=list((root.parent/'.local-tools/jdk17').glob('*/bin/javac'));java_home=str(candidates[0].parent.parent) if candidates else ''
java=pathlib.Path(java_home)/'bin/java' if java_home else 'java';javac=pathlib.Path(java_home)/'bin/javac' if java_home else 'javac'
jar=pathlib.Path(os.environ.get('THUIS_JSON_JAR',str(root.parent/'.local-tools/json-20240303.jar')))
if not jar.exists():raise SystemExit('Set THUIS_JSON_JAR to org.json:json:20240303.jar.')
sdk=pathlib.Path(os.environ.get('THUIS_ANDROID_SDK') or os.environ.get('ANDROID_HOME') or str(root.parent/'.local-tools/android-sdk'))
android=next(sdk.glob('**/android-36/android.jar'),None)
if not android:raise SystemExit('Android SDK 36 is required for compile-time Context types.')
classpath=str(jar)+os.pathsep+str(android)
src=root/'app/src/main/java/nl/thuis/launcher';out=root/'build/java-tests';out.mkdir(parents=True,exist_ok=True)
subprocess.run([sys.executable,str(root/'tools/generate-channel-order.py'),'--check'],check=True)
classes=['IptvSettings','XmlTvStations','XmlTvGuide','DutchProgrammeArtwork','LiveThumbnailStore','HomeTvData','ProgrammeMetadata','ProgrammeMetadataResolver','ProgrammeMetadataCache','LiveTvDiskCache','DiscoveryApi','MediaIdentity','PlexData','MediaData','VideoQuality','CatalogData','PreviewData','PreviewStream','PreviewMedia','LiveTvData','ChannelVariants','ChannelLineups','CountryChannelOrder','ChannelOrderData','CountryLineupLoader','XtreamApi','LivePlayerGuide','ImagePolicy','PlexMetadata','DnsWire','DnsTcpSession','RequestApi','MediaLink','ArtworkFailures','LauncherConfig','BackupData']
tests=sorted((root/'tests').glob('*Test.java'))
subprocess.run([str(javac),'-cp',classpath,'-d',str(out)]+[str(src/(c+'.java')) for c in classes]+list(map(str,tests)),check=True)
for test in tests:subprocess.run([str(java),'-cp',str(out)+os.pathsep+classpath,'nl.thuis.launcher.'+test.stem],cwd=root,check=True)
print(str(len(tests))+' Java suites passed.')
