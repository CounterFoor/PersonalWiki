// 生成 Windows 图标（.ico）。
// 输入：docs/branding/app-icon.png（1024px 源图）
// 输出：composeApp/icons/plume.ico
//
// 为什么手写 ICO：项目不引 png-to-ico 依赖，而 ICO 允许直接内嵌 PNG（Vista+），
// 一个 256×256 的 PNG 条目就能被 jpackage / Windows 资源管理器正常缩放显示。
// 用法：node scripts/make-ico.js
const fs = require('fs');
const path = require('path');

const src = path.join(__dirname, '..', 'docs', 'branding', 'app-icon.png');
const out = path.join(__dirname, '..', 'composeApp', 'icons', 'plume.ico');

const png = fs.readFileSync(src);

// ICONDIR: reserved(2)=0, type(2)=1(png), count(2)=1
// ICONDIRENTRY: w(1)=0(256), h(1)=0(256), colors(1)=0, reserved(1)=0,
//               planes(2)=1, bpp(2)=32, bytes(4), offset(4)=6+16
const header = Buffer.alloc(6);
header.writeUInt16LE(0, 0);
header.writeUInt16LE(1, 2);
header.writeUInt16LE(1, 4);

const entry = Buffer.alloc(16);
entry.writeUInt8(0, 0);   // width 256
entry.writeUInt8(0, 1);   // height 256
entry.writeUInt8(0, 2);   // palette
entry.writeUInt8(0, 3);   // reserved
entry.writeUInt16LE(1, 4);   // color planes
entry.writeUInt16LE(32, 6);  // bits per pixel
entry.writeUInt32LE(png.length, 8);
entry.writeUInt32LE(6 + 16, 12);

fs.mkdirSync(path.dirname(out), { recursive: true });
fs.writeFileSync(out, Buffer.concat([header, entry, png]));
console.log(`wrote ${out} (${png.length + 22} bytes)`);
