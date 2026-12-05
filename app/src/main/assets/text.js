/* UI copy is translated at its source; provider data and protocol values are unchanged. */
var tr = (key,...values) => globalThis.ThuisI18n ? globalThis.ThuisI18n.t(key,...values) : key.replace(/\{(\d+)\}/g,(_,i)=>String(values[+i]??""));
/* Presentation-only Dutch labels. Keep server identifiers and request state values unchanged. */
(function(root,factory){if(typeof module==='object'&&module.exports)module.exports=factory();else root.ThuisText=factory();})(typeof window!=='undefined'?window:this,function(){
  'use strict';
  const statuses={Available:tr("Beschikbaar"),'Partly available':tr("Deels beschikbaar"),Declined:tr("Afgewezen"),Processing:tr("In behandeling"),Requested:tr("Aangevraagd"),'Not requested':tr("Niet aangevraagd"),Approved:tr("Goedgekeurd"),'Pending approval':tr("Wacht op goedkeuring")};
  const credits={Director:tr("Regisseur"),Directing:tr("Regie"),Writer:tr("Schrijver"),Writing:tr("Scenario"),Creator:tr("Maker"),Screenplay:tr("Scenario"),Producer:tr("Producent"),'Executive Producer':tr("Uitvoerend producent"),Production:tr("Productie"),Acting:tr("Acteren"),Actor:tr("Acteur"),Actress:tr("Actrice"),Crew:tr("Makers"),Cast:tr("Cast"),Camera:tr("Camera"),Sound:tr("Geluid"),Editing:tr("Montage"),Art:tr("Vormgeving"),'Visual Effects':tr("Visuele effecten"),'Costume & Make-Up':tr("Kostuums en make-up"),Lighting:tr("Belichting")};
  function requestStatus(value){return statuses[value]||tr("Status onbekend");}
  // Call for metadata roles/departments only, never character names, titles or descriptions.
  function credit(value){return String(value||'').split(' · ').map(v=>credits[v]||v).join(' · ');}
  function scope(value){return value==='Movie'?tr("Film"):value==='All listed seasons'?tr("Alle getoonde seizoenen"):String(value||'').replace(/^Season (\d+)$/,tr("Seizoen $1"));}
  return {requestStatus,credit,scope};
});
