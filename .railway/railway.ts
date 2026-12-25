import { database, defineRailway, github, preserve, project, service } from 'railway/iac';

/**
 * Everything the vault needs on Railway. Read docs/deployment.md first: whatever a project holds
 * and this file does not name is deleted by `railway config apply`, so use a project of its own.
 *
 * preserve() stands for a value that is set in Railway and never written here.
 */
export default defineRailway(() => {
  // postgres() would install version 18. The application is tested with 17.
  const db = database('postgres', 'postgres', {
    image: 'ghcr.io/railwayapp-templates/postgres-ssl:17',
    output: 'DATABASE_URL',
    defaultMountPath: '/var/lib/postgresql/data',
  });

  const app = service('app', {
    source: github('DanielFuzzy/fuzz-tienda', { branch: 'main' }),
    build: { builder: 'DOCKERFILE', dockerfilePath: 'Dockerfile' },
    // Add the public address here: domains: ['vault.example.com'],
    replicas: 1,
    deploy: {
      healthcheckPath: '/actuator/health/readiness',
      healthcheckTimeout: 180,
      restartPolicyType: 'ON_FAILURE',
      restartPolicyMaxRetries: 10,
      // The application gives running requests 30 seconds to finish.
      drainingSeconds: 40,
    },
    env: {
      CYMBAL_DB_URL:
        'jdbc:postgresql://${{postgres.PGHOST}}:${{postgres.PGPORT}}/${{postgres.PGDATABASE}}',
      CYMBAL_DB_USERNAME: db.env.PGUSER,
      CYMBAL_DB_PASSWORD: db.env.PGPASSWORD,
      CYMBAL_CLIENT_ADDRESS_HEADER: 'X-Real-IP',
      CYMBAL_PUBLIC_URL: preserve(),
      CYMBAL_OWNER_USERNAME: preserve(),
      CYMBAL_OWNER_PASSWORD_HASH: preserve(),
      CYMBAL_MEDIA_BUCKET: preserve(),
      CYMBAL_MEDIA_REGION: preserve(),
      AWS_ACCESS_KEY_ID: preserve(),
      AWS_SECRET_ACCESS_KEY: preserve(),
      CYMBAL_AI_API_KEY: preserve(),
      CYMBAL_AI_PROVIDER: preserve(),
      CYMBAL_AI_MODEL: preserve(),
    },
  });

  return project('cymbal-vault', { resources: [db, app] });
});
