const { getDefaultConfig } = require('expo/metro-config');
require('./scripts/build-receipt-viewer.cjs')();
module.exports = getDefaultConfig(__dirname);
