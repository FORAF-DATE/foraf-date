// Lint rules of the Web and Desktop clients: TypeScript, React Hooks and the folder rules of clients/README.md.
import js from '@eslint/js'
import { defineConfig, globalIgnores } from 'eslint/config'
import reactHooks from 'eslint-plugin-react-hooks'
import tseslint from 'typescript-eslint'

// Each entry is an import that some folder may not have.
const pages = { regex: '(^|/)pages/', message: 'Only pages/ and routes/ import from pages/.' }
const services = { regex: '(^|/)services/', message: 'This folder does not talk to the API.' }
const hooks = { regex: '(^|/)hooks/', message: 'utils/ holds pure code: no hooks.' }
const react = { regex: '^react(-dom|-router-dom)?(/|$)', message: 'utils/ holds pure code: no React.' }
const effects = {
  name: 'react',
  importNames: ['useEffect', 'useLayoutEffect'],
  message: 'Effects belong in hooks/.',
}
const state = {
  name: 'react',
  importNames: ['useState', 'useReducer'],
  message: 'components/ui receives everything through props.',
}

// A later block replaces the options of a rule, so each folder lists all its restrictions.
const folder = (name, patterns, paths = []) => ({
  files: [`clients/*/src/${name}/**/*.{ts,tsx}`],
  rules: { 'no-restricted-imports': ['error', { patterns, paths }] },
})

export default defineConfig(
  globalIgnores(['**/build/', '**/dist/', '**/dist-electron/', '**/release/', '**/node_modules/']),
  {
    files: ['clients/**/*.{ts,tsx}'],
    extends: [js.configs.recommended, tseslint.configs.recommended],
    plugins: { 'react-hooks': reactHooks },
    rules: {
      'react-hooks/rules-of-hooks': 'error',
      'react-hooks/exhaustive-deps': 'error',
      // `interface Window extends Partial<Bridges> {}` is how a global type is extended.
      '@typescript-eslint/no-empty-object-type': ['error', { allowInterfaces: 'with-single-extends' }],
    },
  },
  {
    files: ['clients/*/src/**/*.{ts,tsx}'],
    ignores: ['clients/*/src/{pages,routes}/**'],
    rules: { 'no-restricted-imports': ['error', { patterns: [pages] }] },
  },
  folder('components/ui', [pages, services], [effects, state]),
  folder('components/layout', [pages]),
  folder('utils', [pages, services, hooks, react]),
  folder('pages', [], [effects]),
  {
    files: ['clients/*/src/pages/**/*.tsx'],
    rules: {
      'no-restricted-syntax': ['error', {
        selector: 'JSXOpeningElement[name.name=/^(button|input|select)$/]',
        message: 'Use the pieces of components/ui instead of raw controls.',
      }],
    },
  },
  {
    files: ['clients/*/src/hooks/**/*.{ts,tsx}'],
    rules: {
      'no-restricted-syntax': ['error', {
        selector: 'JSXElement, JSXFragment',
        message: 'Hooks do not draw: move the JSX to a component.',
      }],
    },
  },
)
