import { bucket, database, defineRailway, github, preserve, project, service } from 'railway/iac';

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

  // Browsers may upload only after the address of the application is allowed in the bucket's
  // settings, see docs/deployment.md. Rules that are not named here stay as they are.
  const media = bucket('media', {
    region: 'iad',
    expiryRules: [{ prefix: 'temporary/', days: 2 }],
  });

  // Cuts cymbals out of photos. Reachable only from this project. It needs about 3 GB, but only while
  // it works on a photo.
  const cutout = service('cutout', {
    source: github('DanielFuzzy/fuzz-tienda', { branch: 'main', rootDirectory: 'cutout' }),
    build: { builder: 'DOCKERFILE', dockerfilePath: 'Dockerfile', watchPatterns: ['/cutout/**'] },
    replicas: 1,
    deploy: {
      healthcheckPath: '/health',
      restartPolicyType: 'ON_FAILURE',
      restartPolicyMaxRetries: 10,
    },
    env: {
      PORT: '8000',
      CUTOUT_TOKEN: preserve(),
      CUTOUT_THREADS: '8',
      MALLOC_ARENA_MAX: '2',
    },
  });

  const app = service('app', {
    source: github('DanielFuzzy/fuzz-tienda', { branch: 'main' }),
    build: { builder: 'DOCKERFILE', dockerfilePath: 'Dockerfile' },
    // Add the public address here: domains: ['vault.example.com'],
    replicas: 1,
    deploy: {
      healthcheckPath: '/actuator/health/readiness',
      healthcheckTimeout: 300,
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
      PORT: '8080',
      CYMBAL_PUBLIC_URL: 'https://${{RAILWAY_PUBLIC_DOMAIN}}',
      CYMBAL_OWNER_USERNAME: 'owner',
      CYMBAL_OWNER_PASSWORD_HASH: preserve(),
      CYMBAL_MEDIA_BUCKET: '${{media.BUCKET}}',
      CYMBAL_MEDIA_REGION: '${{media.REGION}}',
      CYMBAL_MEDIA_ENDPOINT: '${{media.ENDPOINT}}',
      AWS_ACCESS_KEY_ID: '${{media.ACCESS_KEY_ID}}',
      AWS_SECRET_ACCESS_KEY: '${{media.SECRET_ACCESS_KEY}}',
      CYMBAL_AI_API_KEY: preserve(),
      CYMBAL_AI_PROVIDER: 'openai',
      CYMBAL_AI_MODEL: preserve(),
      CYMBAL_CUTOUT_URL: 'http://${{cutout.RAILWAY_PRIVATE_DOMAIN}}:8000',
      CYMBAL_CUTOUT_TOKEN: '${{cutout.CUTOUT_TOKEN}}',
    },
  });

  return project('cymbal-vault', { resources: [db, media, cutout, app] });
});
