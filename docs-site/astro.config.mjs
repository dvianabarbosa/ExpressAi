import { defineConfig } from 'astro/config';
import starlight from '@astrojs/starlight';
import starlightLinksValidator from 'starlight-links-validator';

// Single live version, English at root. Sidebar slugs are locale-agnostic;
// Starlight resolves each slug under /, /es/ and /pt-br/ with fallback.
const sidebar = [
  {
    label: 'Getting started',
    translations: { es: 'Primeros pasos', 'pt-br': 'Primeiros passos' },
    items: [
      'getting-started/account',
      'getting-started/create-assistant',
      'getting-started/connect-whatsapp',
      'getting-started/connect-instagram',
      'getting-started/dashboard',
    ],
  },
  {
    label: 'Settings',
    translations: { es: 'Configuración', 'pt-br': 'Configurações' },
    items: [
      'settings/general',
      'settings/business-profile',
      'settings/knowledge',
      'settings/contacts',
      'settings/catalog',
      'settings/integrations',
      'settings/templates',
      'settings/danger-zone',
    ],
  },
  {
    label: 'Conversations',
    translations: { es: 'Conversaciones', 'pt-br': 'Conversas' },
    items: [
      'conversations/inbox',
      'conversations/pause-and-resume',
      'conversations/customer-memory',
      'conversations/orders',
      'conversations/marketing-opt-out',
    ],
  },
  {
    label: 'Announcements',
    translations: { es: 'Anuncios', 'pt-br': 'Avisos' },
    items: ['announcements/send', 'announcements/scheduled'],
  },
  {
    label: 'Automations',
    translations: { es: 'Automatizaciones', 'pt-br': 'Automações' },
    items: [
      'automations',
      'automations/daily-reminder',
      'automations/order-cutoff',
      'automations/referral-rewards',
      'automations/surveys',
      'automations/appointment-reminders',
      'automations/meal-planner',
      'automations/vacation-mode',
      'automations/owner-activity-alerts',
      'automations/operating-hours',
    ],
  },
  {
    label: 'Voice calls',
    translations: { es: 'Llamadas de voz', 'pt-br': 'Chamadas de voz' },
    items: ['voice-calls/setup', 'voice-calls/ordering', 'voice-calls/voicemail'],
  },
  {
    label: 'Instagram Lab',
    items: ['instagram-lab/create-post', 'instagram-lab/schedule-and-publish'],
  },
  {
    label: 'Owner assistant',
    translations: { es: 'Asistente del propietario', 'pt-br': 'Assistente do proprietário' },
    items: [
      'owner-assistant/link-number',
      'owner-assistant/capabilities',
      'owner-assistant/confirmations-and-commands',
      'owner-assistant/email-and-alerts',
    ],
  },
  {
    label: 'Plans and billing',
    translations: { es: 'Planes y facturación', 'pt-br': 'Planos e cobrança' },
    items: ['billing/plans-and-usage'],
  },
  {
    label: 'Developers',
    translations: { es: 'Desarrolladores', 'pt-br': 'Desenvolvedores' },
    items: ['developers/api-keys', 'developers/rest-api', 'developers/webhooks'],
  },
  {
    label: 'Troubleshooting',
    translations: { es: 'Solución de problemas', 'pt-br': 'Solução de problemas' },
    items: [
      'troubleshooting/not-replying',
      'troubleshooting/whatsapp-connection',
      'troubleshooting/instagram',
    ],
  },
  {
    label: 'Glossary',
    translations: { es: 'Glosario', 'pt-br': 'Glossário' },
    items: ['glossary'],
  },
];

export default defineConfig({
  site: 'https://docs.expressai.bot',
  trailingSlash: 'always',
  integrations: [
    starlight({
      title: 'ExpressAi Docs',
      description: 'Help for ExpressAi business owners and developers.',
      defaultLocale: 'root',
      locales: {
        root: { label: 'English', lang: 'en' },
        es: { label: 'Español', lang: 'es' },
        'pt-br': { label: 'Português (BR)', lang: 'pt-BR' },
      },
      sidebar,
      customCss: ['./src/styles/custom.css'],
      components: {
        Head: './src/components/Head.astro',
        // Light by default (brand surface); see the two components for why.
        ThemeProvider: './src/components/ThemeProvider.astro',
        ThemeSelect: './src/components/ThemeSelect.astro',
      },
      plugins: [
        // errorOnFallbackPages is false until every English page has es + pt-br
        // translations; tighten to true at the full trilingual launch.
        starlightLinksValidator({ errorOnFallbackPages: false }),
      ],
    }),
  ],
});
