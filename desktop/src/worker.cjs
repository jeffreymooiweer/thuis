'use strict';
const readline = require('node:readline');
const {installer} = require('./installer.cjs');
const [dataDir, payloadDir, languages] = process.argv.slice(2);
const write = message => process.stdout.write(JSON.stringify(message) + '\n');
const dialogs = new Map();
let nextId = 0;
function dialog(kind, options) {
  const id = ++nextId;
  return new Promise((resolve, reject) => {
    dialogs.set(id, {resolve, reject});
    write({dialog:kind, id, options});
  });
}
const backend = installer({dataDir, payloadDir, systemLanguages:[...JSON.parse(languages), Intl.DateTimeFormat().resolvedOptions().locale], version:require('../package.json').version,
  title:value=>write({event:'title', value}), reload:()=>write({event:'reload'}), progress:value=>write({event:'progress', value}),
  openDialog:options=>dialog('open',options), saveDialog:options=>dialog('save',options), question:options=>dialog('question',options),
  external:url=>dialog('external',{url})});
const lines = readline.createInterface({input:process.stdin, crlfDelay:Infinity});
lines.on('line', async line => {
  let id;
  try {
    const message = JSON.parse(line);
    if ('dialogReply' in message) {
      const waiter = dialogs.get(message.dialogReply);
      if (waiter) { dialogs.delete(message.dialogReply); if (message.error) waiter.reject(Error(message.error)); else waiter.resolve(message.value); }
      return;
    }
    id = message.id;
    if (!Number.isSafeInteger(id) || !Array.isArray(message.args)) throw Error('Invalid request');
    const handlers = await backend;
    const value = await handlers.invoke(message.method, ...message.args);
    write({id, value:value === undefined ? null : value});
  } catch (error) { write({id, error:String(error.message || error).slice(0,2000)}); }
});
lines.on('close', () => {for (const waiter of dialogs.values()) waiter.reject(Error('Window closed')); dialogs.clear();});
