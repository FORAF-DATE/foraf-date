#!/usr/bin/env node
/*
 * Cross-platform Maven Wrapper launcher.
 *
 * Turbo package scripts run with the package directory as their working
 * directory, but the wrapper file name differs between platforms
 * (`mvnw` on POSIX, `mvnw.cmd` on Windows). This script keeps the npm
 * scripts in services/* identical on every platform.
 */
'use strict';

const { spawnSync } = require('node:child_process');
const { existsSync } = require('node:fs');
const path = require('node:path');

const cwd = process.cwd();
const isWindows = process.platform === 'win32';
const wrapper = path.join(cwd, isWindows ? 'mvnw.cmd' : 'mvnw');

if (!existsSync(wrapper)) {
  console.error(`[mvn] Maven Wrapper not found at ${wrapper}`);
  process.exit(1);
}

const args = process.argv.slice(2);
let result;

if (isWindows) {
  // cmd.exe needs the wrapper as the first command token. Passing the
  // arguments as an array lets Node apply its Windows quoting rules without
  // inserting literal backslash escapes (cmd.exe does not understand them).
  result = spawnSync(
    process.env.ComSpec || 'cmd.exe',
    ['/d', '/s', '/c', wrapper, ...args],
    { cwd, stdio: 'inherit' },
  );
} else {
  result = spawnSync(wrapper, args, { cwd, stdio: 'inherit' });
}

if (result.error) {
  console.error(result.error);
  process.exit(1);
}

process.exit(result.status === null ? 1 : result.status);
