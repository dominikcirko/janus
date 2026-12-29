const target = process.env['JANUS_AUTHORIZATION_SERVER_URL'];

if (!target?.trim()) {
  throw new Error('JANUS_AUTHORIZATION_SERVER_URL is required to start the development proxy');
}

let url;
try {
  url = new URL(target);
} catch {
  throw new Error('JANUS_AUTHORIZATION_SERVER_URL must be a valid HTTP or HTTPS URL');
}

if (!['http:', 'https:'].includes(url.protocol)) {
  throw new Error('JANUS_AUTHORIZATION_SERVER_URL must use HTTP or HTTPS');
}

module.exports = [
  {
    context: ['/oauth2/**', '/api/v1/organizations/register', '/api/v1/dashboard/**'],
    target,
    changeOrigin: true,
  },
];
