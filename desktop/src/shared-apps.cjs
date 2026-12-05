'use strict';
// A shared UID is not a general license to change system packages. This
// exception only permits reversible per-user disabling of the retail demo
// on the inspected Philips Oreo firmware. Never uninstall or clear its data.
const profile={
 package:'org.droidtv.demome',manufacturer:'philips',model:'TPM171E',
 firmware:'Philips/PH7M_EU_5596/PH7M_EU_5596:8.0.0/OC/4718:user/release-keys',
 version:'5',sharedUser:'ord.droidtv.eum',
 members:['org.droidtv.demome','org.droidtv.eum','org.droidtv.sticker'],
};
function sharedDisableProfile(row,device){
 return row.system&&row.package===profile.package&&device.manufacturer?.toLowerCase()===profile.manufacturer&&device.model===profile.model&&device.firmware===profile.firmware?profile:null;
}
async function sharedDisableAllowed(adb,serial,row,device,state,action){
 const p=sharedDisableProfile(row,device);
 if(!p||action!=='disable'||!state.shared||state.sharedUser!==p.sharedUser||state.version!==p.version||!Number.isSafeInteger(state.uid)||state.uid%100000<10000)return false;
 // Include uninstalled members too: a missing or additional sibling means
 // this is not the group reviewed for this firmware. Re-read before apply.
 const text=await adb.shell(serial,'pm','list','packages','-U','-u','--user',device.user),members=[];
 const expectedUid=Number(device.user)*100000+state.uid%100000;
 const lines=text.trim().split(/\r?\n/);
 for(const line of lines){
  const match=line.match(/^package:([A-Za-z][A-Za-z0-9_.]+) uid:(\d+)$/);
  if(!match)return false;
  if(Number(match[2])===expectedUid)members.push(match[1]);
 }
 return JSON.stringify(members.sort())===JSON.stringify(p.members);
}
module.exports={sharedDisableProfile,sharedDisableAllowed};
