// Run from the repository root using the web image's bundled Sharp.
const fs = require("node:fs");
const path = require("node:path");
const sharp = require("sharp");
const mark = require("../components/mark.json");
const res = "apps/mobile/android/app/src/main/res";
const catalog = "apps/mobile/ios/Runner/Assets.xcassets/AppIcon.appiconset";
const check = process.argv.includes("--check");

function output(file, data) {
  if (check) {
    if (!fs.readFileSync(file).equals(Buffer.from(data))) throw Error("Stale asset: " + file);
  } else {
    fs.mkdirSync(path.dirname(file), {recursive:true});
    fs.writeFileSync(file, data);
  }
}
function svg(size, radius=0, transparent=false) {
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64" width="${size}" height="${size}">
  ${transparent ? "" : `<rect width="64" height="64" rx="${radius}" fill="${mark.teal}"/>`}
  <path fill="#ffffff" fill-rule="evenodd" transform="translate(32 32) scale(${transparent ? 1.55 : 1.12}) translate(-20 -22)" d="${mark.path}"/>
</svg>
`;
}
async function png(file, size, transparent=false) {
  const image = sharp(Buffer.from(svg(size*4,0,transparent))).resize(size,size);
  if (!transparent) image.removeAlpha();
  output(file, await image.png().toBuffer());
}
async function build() {
  output("apps/web/app/icon.svg",svg(64,15));
  await png("apps/web/app/apple-icon.png",180);
  await png("apps/mobile/assets/satark.png",384,true);
  for (const [density,size] of Object.entries({mdpi:48,hdpi:72,xhdpi:96,xxhdpi:144,xxxhdpi:192}))
    await png(`${res}/mipmap-${density}/ic_launcher.png`,size);
  const sizes = new Map(require("../../../"+catalog+"/Contents.json").images.map(i=>
    [i.filename,parseFloat(i.size)*parseInt(i.scale)]));
  for (const [name,size] of sizes) await png(catalog+"/"+name,size);
  output(res+"/drawable/ic_satark.xml",`<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="32dp" android:height="32dp" android:viewportWidth="44" android:viewportHeight="44">
    <group android:translateX="2">
        <path android:fillColor="#FFFFFF" android:fillType="evenOdd"
            android:pathData="${mark.path}"/>
    </group>
</vector>
`);
  output(res+"/values/brand.xml",`<resources>
    <color name="satark_teal">${mark.teal}</color>
</resources>
`);
}
build().catch(error=>{ console.error(error); process.exitCode=1; });
