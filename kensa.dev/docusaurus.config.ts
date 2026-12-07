import {themes as prismThemes} from 'prism-react-renderer';
import type {Config} from '@docusaurus/types';
import type * as Preset from '@docusaurus/preset-classic';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import versionPlaceholders from './src/remark/versionPlaceholders';
import { kensaLight } from './src/prism/kensaLight';

const kensaVersion = readFileSync(resolve(__dirname, '../version.txt'), 'utf8').trim();
// The current build-plugin release is the first row of the Gradle plugin's compatibility
// matrix, which every plugin release adds to.
const kensaPluginVersion = readFileSync(resolve(__dirname, 'docs/build-plugins/gradle-plugin.md'), 'utf8')
    .match(/^\| (\d+\.\d+\.\d+)\s+\|/m)?.[1] ?? '<plugin-version>';

const config: Config = {
  title: 'Kensa',
  tagline: 'BDD Testing for Kotlin & Java',
  favicon: 'img/Logo.svg',

  // Future flags, see https://docusaurus.io/docs/api/docusaurus-config#future
  future: {
    v4: true, // Improve compatibility with the upcoming Docusaurus v4
  },

  url: 'https://kensa.dev',
  baseUrl: '/',

  // GitHub pages deployment config.
  organizationName: 'kensa-dev',
  projectName: 'kensa',

  trailingSlash: false,

  onBrokenLinks: 'throw',
  onBrokenMarkdownLinks: 'warn',

  // Even if you don't use internationalization, you can use this field to set
  // useful metadata like html lang. For example, if your site is Chinese, you
  // may want to replace "en" with "zh-Hans".
  i18n: {
    defaultLocale: 'en',
    locales: ['en'],
  },

  customFields: {
    kensaVersion,
    kensaPluginVersion,
    // The live report the homepage embeds. Override for a local check of an unreleased
    // report UI: KENSA_REPORT_BASE=http://localhost:3001/ npm run start
    reportBase: process.env.KENSA_REPORT_BASE ?? 'https://clearwave.kensa.dev/',
  },

  themes: [
    '@saucelabs/theme-github-codeblock',
    [
      '@easyops-cn/docusaurus-search-local',
      {
        hashed: true,
        indexBlog: true,
        highlightSearchTermsOnTargetPage: true,
      },
    ],
  ],


  presets: [
    [
      'classic',
      {
        docs: {
          sidebarPath: './sidebars.ts',
          remarkPlugins: [[versionPlaceholders, { kensaVersion, kensaPluginVersion }]],
          // Custom `:::experimental` admonition, rendered by src/theme/Admonition/Types.tsx.
          // extendDefaults keeps note/tip/info/warning/danger.
          admonitions: {
            keywords: ['experimental'],
            extendDefaults: true,
          },
          // Released docs serve at /docs/; work in progress at /docs/next/. A fix to
          // released docs goes into versioned_docs/version-1.0 as well as docs/.
          // The local search plugin indexes only the latest released version.
          // Next is noindex: Google was indexing /docs/next/ pages as duplicates of their
          // /docs/ twins and picking its own canonical (Search Console, 2026-10-26).
          lastVersion: '1.0',
          versions: {
            current: { label: 'Next', path: 'next', banner: 'unreleased', noIndex: true },
            '1.0': { label: '1.0' },
          },
        },
        blog: {
          // Drives the /blog listing <title>; the default is a bare "Blog".
          blogTitle: 'Kensa Blog: BDD & Testing for the JVM',
          // Drives the /blog listing meta description; the default is empty.
          blogDescription: 'Writing readable Given-When-Then tests for Kotlin and Java: BDD without Gherkin, feature files or step definitions.',
          showReadingTime: true,
          blogSidebarTitle: 'All posts',
          blogSidebarCount: 'ALL',
        },
        sitemap: {
          changefreq: 'weekly',
          priority: 0.5,
          // Keep the noindex Next docs out of the sitemap.
          ignorePatterns: ['/docs/next/**'],
        },
        gtag: {
          trackingID: 'G-XBGTKEJ8KH',
          anonymizeIP: true,
        },
        theme: {
          customCss: './src/css/custom.css',
        },
      } satisfies Preset.Options,
    ],
  ],

  plugins: [
    [
      '@docusaurus/plugin-client-redirects',
      {
        redirects: [
          // Bare top-level paths external links/search engines have indexed
          // without the /docs prefix, so point them at the real doc routes.
          {from: '/build-plugins', to: '/docs/category/build-plugins'},
          {from: '/docs', to: '/docs/intro'},
        ],
      },
    ],
  ],

  themeConfig: {
    colorMode: {
      respectPrefersColorScheme: true,
    },
    // Replace with your project's social card
    image: 'img/report-example.png',
    navbar: {
      title: 'Kensa',
      logo: {
        alt: 'Kensa Logo',
        src: 'img/kensa-mark.svg',
        srcDark: 'img/kensa-mark.svg',
      },
      items: [
        {
          type: 'docSidebar',
          sidebarId: 'tutorialSidebar',
          position: 'left',
          label: 'Docs',
        },
        {
          to: '/docs/category/quickstart-guide',
          position: 'left',
          label: 'Quickstart',
        },
        {
          to: '/blog',
          label: 'Blog',
          position: 'left',
        },
        {
          href: `https://github.com/kensa-dev/kensa/releases/tag/${kensaVersion}`,
          label: `Release ${kensaVersion}`,
          position: 'right',
        },
        { type: 'docsVersionDropdown', position: 'right' },
        {
          href: 'https://github.com/kensa-dev/kensa',
          label: 'GitHub',
          position: 'right',
        },
      ],
    },
    footer: {
      style: 'dark',
      logo: {
        alt: 'Kensa',
        src: 'img/kensa-mark.svg',
        width: 36,
        height: 36,
      },
      links: [
        {
          title: 'Learn',
          items: [
            { label: 'Quickstart', to: '/docs/quickstart/kotlin-quickstart' },
            { label: 'Documentation', to: '/docs/intro' },
            { label: 'API Reference', to: '/docs/api/overview' },
            { label: 'AI Agent Skills', to: '/docs/agent-skills' },
            { label: 'Roadmap', to: '/docs/roadmap' },
          ],
        },
        {
          title: 'Project',
          items: [
            { label: 'GitHub', href: 'https://github.com/kensa-dev/kensa' },
            { label: 'Discussions', href: 'https://github.com/kensa-dev/kensa/discussions' },
            { label: 'Releases', href: 'https://github.com/kensa-dev/kensa/releases' },
            { label: 'Issues', href: 'https://github.com/kensa-dev/kensa/issues' },
            { label: 'Maven Central', href: 'https://central.sonatype.com/search?q=dev.kensa' },
            { label: 'Privacy', to: '/privacy' },
          ],
        },
      ],
      copyright: `Kensa is Apache 2.0, built by Paul Brooks. Questions and ideas go to <a href="https://github.com/kensa-dev/kensa/discussions">GitHub Discussions</a>.<br/>© ${new Date().getFullYear()} Kensa: BDD Testing for Kotlin &amp; Java<span class="footer__company">Seru Systems Limited, registered in England and Wales, no. 04819260. Registered office: 71-75 Shelton Street, Covent Garden, London WC2H 9JQ.</span><img referrerpolicy="no-referrer-when-downgrade" src="https://pixel.kensa.dev/a.png?x-pxid=7bf98287-8922-411b-9e30-83795b548c1f" alt="" aria-hidden="true" width="1" height="1" />`,
    },
    prism: {
      theme: kensaLight,
      darkTheme: prismThemes.dracula,
        additionalLanguages: ['java'],
      },
  } satisfies Preset.ThemeConfig,
};

export default config;
