import { defineCollection } from 'astro:content';
import { docsLoader, i18nLoader } from '@astrojs/starlight/loaders';
import { docsSchema, i18nSchema } from '@astrojs/starlight/schema';
import { z } from 'astro/zod';

// Non-English pages carry translation provenance plus the hash of the exact
// English source (body + title + description), glossary and prompt version
// they were generated from. translate-check enforces this contract.
export const collections = {
  docs: defineCollection({
    loader: docsLoader(),
    schema: docsSchema({
      extend: z.object({
        translation: z.enum(['generated', 'manual']).optional(),
        source_hash: z.string().regex(/^[0-9a-f]{64}$/).optional(),
      }),
    }),
  }),
  i18n: defineCollection({ loader: i18nLoader(), schema: i18nSchema() }),
};
