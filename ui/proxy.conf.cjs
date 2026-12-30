function serviceUrl(setting) {
  const target = process.env[setting];

  if (!target?.trim()) {
    throw new Error(`${setting} is required to start the development proxy`);
  }

  let url;
  try {
    url = new URL(target);
  } catch {
    throw new Error(`${setting} must be a valid HTTP or HTTPS URL`);
  }

  if (!['http:', 'https:'].includes(url.protocol)) {
    throw new Error(`${setting} must use HTTP or HTTPS`);
  }
  return target;
}

module.exports = [
  {
    context: [
      '/oauth2/**',
      '/api/v1/organizations/register',
      '/api/v1/dashboard/**',
      '/api/v1/clients',
      '/api/v1/clients/**',
    ],
    target: serviceUrl('JANUS_AUTHORIZATION_SERVER_URL'),
    changeOrigin: true,
  },
  {
    context: [
      '/api/v1/organizations/**',
      '/api/v1/tenants/**',
      '/api/v1/tenant-memberships/**',
      '/api/v1/organization-memberships/**',
    ],
    target: serviceUrl('JANUS_TENANCY_SERVICE_URL'),
    changeOrigin: true,
  },
  {
    context: ['/api/v1/users', '/api/v1/users/**'],
    target: serviceUrl('JANUS_IDENTITY_SERVICE_URL'),
    changeOrigin: true,
  },
  {
    context: ['/api/v1/logs', '/api/v1/logs/**'],
    target: serviceUrl('JANUS_LOGGING_SERVICE_URL'),
    changeOrigin: true,
  },
];
