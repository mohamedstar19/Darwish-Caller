import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vite';

/** The name is temporary, so the pages read it from here. */
const NAME = 'مين؟';
/** The app version on offer, same as versionName in the Android build. Its file must be in downloads/ on the server
 * before this goes live. While it is empty the page says the app is coming, with no button. */
const APP_VERSION = '0.3.0';
const GET_APP = APP_VERSION
  ? `<div class="get"><a class="button" href="/download/meen-${APP_VERSION}.apk" download>نزّل التطبيق</a><p>النسخة <bdi dir="ltr">${APP_VERSION}</bdi> لأندرويد 10 وطالع. لو موبايلك سألك، اسمح للمتصفح يثبّت تطبيقات.</p></div>`
  : '<p class="soon">قريبًا على أندرويد 10 وطالع</p>';

const page = (file: string) => fileURLToPath(new URL(file, import.meta.url));

export default defineConfig({
  plugins: [{
    name: 'site-text',
    transformIndexHtml: (html) => html
      .replaceAll('%NAME%', NAME)
      .replaceAll('%GET_APP%', GET_APP),
  }],
  build: { rolldownOptions: { input: [page('index.html'), page('privacy.html'), page('remove.html')] } },
  server: { proxy: { '/v1': 'http://127.0.0.1:3000' } },
});
