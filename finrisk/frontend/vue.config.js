const { defineConfig } = require("@vue/cli-service");
module.exports = defineConfig({
  publicPath: process.env.NODE_ENV === "production" ? "/ui/" : "/",
  outputDir: "../src/main/resources/static/ui",
  productionSourceMap: false,
  parallel: false,
  devServer: {
    host: "127.0.0.1",
    port: 8085,
    proxy: { "/api": { target: "http://127.0.0.1:8096", changeOrigin: true } },
  },
});
