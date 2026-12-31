import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vite';

/** The name is temporary, so the pages read it from here. */
const NAME = 'مين؟';
/** The store or download address. While it is empty the page says the app is coming, with no button. */
const APP_URL = '';

const page = (file: string) => fileURLToPath(new URL(file, import.meta.url));

export default defineConfig({
  plugins: [{
    name: 'site-text',
    transformIndexHtml: (html) => html
      .replaceAll('%NAME%', NAME)
      .replaceAll('%GET_APP%', APP_URL ? `<a class="button" href="${APP_URL}">نزّل التطبيق</a>` : '<p class="soon">قريبًا على أندرويد 10 وطالع</p>'),
  }],
  build: { rolldownOptions: { input: [page('index.html'), page('privacy.html'), page('remove.html')] } },
  server: { proxy: { '/v1': 'http://127.0.0.1:3000' } },
});
