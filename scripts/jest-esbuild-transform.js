/*
 * Jest transform based on esbuild. MobX 6 needs the legacy TypeScript
 * decorators, which esbuild >= 0.18 only applies when told so explicitly.
 */
const { transformSync } = require('esbuild');
const { extname } = require('node:path');

module.exports = {
  process(source, filename) {
    const { code, map } = transformSync(source, {
      loader: extname(filename).slice(1),
      format: 'cjs',
      target: 'node20',
      sourcemap: 'both',
      sourcefile: filename,
      tsconfigRaw: {
        compilerOptions: {
          experimentalDecorators: true,
          useDefineForClassFields: true,
          jsx: 'react-jsx',
        },
      },
    });
    return { code, map };
  },
};
