const dns = require('node:dns')

const lookup = dns.lookup
const microsoftHosts = new Set(['login.microsoftonline.com', 'graph.microsoft.com'])

dns.lookup = function lookupMicrosoftOverIpv4(hostname, options, callback) {
  if (!microsoftHosts.has(hostname)) {
    return lookup.apply(this, arguments)
  }

  if (typeof options === 'function') return lookup(hostname, 4, options)
  if (typeof options === 'number') return lookup(hostname, options || 4, callback)
  return lookup(hostname, { ...options, family: options?.family || 4 }, callback)
}
