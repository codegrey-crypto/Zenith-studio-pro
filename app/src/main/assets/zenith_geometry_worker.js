/**
 * Zenith Studio Native Web Worker (`zenith_geometry_worker.js`)
 *
 * Offloads CPU-blocking geometry extrusion, heavy pixel filters, and project JSON
 * encoding off the WebView main thread using native Transferable ArrayBuffers
 * (`self.postMessage(payload, transferables)`) with zero third-party wrapper libraries.
 *
 * Cancellation Safety:
 * Tracks monotonic `jobId` per `channel`. Newer jobs or explicit `cancel` messages
 * deterministically supersede stale work so slow mobile GPUs/CPUs never build a backlog.
 */
'use strict';

const latestJobByChannel = Object.create(null);

function isSuperseded(channel, jobId) {
  return (latestJobByChannel[channel] || 0) !== jobId;
}

/**
 * Off-thread 2D contour -> beveled 3D extrusion buffer generator.
 * Input `contourXY` is a flat Float32Array [x0, y0, x1, y1, ...].
 * Returns Transferable typed arrays (positions, normals, uvs, indices).
 */
function buildExtrudedGeometryJob(jobId, channel, payload) {
  const contourXY = new Float32Array(payload.contourBuffer);
  const pointCount = (contourXY.length / 2) | 0;
  if (pointCount < 3) {
    return {
      positions: new Float32Array(0),
      normals: new Float32Array(0),
      uvs: new Float32Array(0),
      indices: new Uint32Array(0)
    };
  }

  const depth = Math.max(0.02, Math.min(2.0, payload.depth || 0.35));
  const halfDepth = depth * 0.5;
  const bevelSize = Math.max(0, Math.min(0.15, payload.bevelSize || 0.02));
  const bevelSegs = Math.max(0, Math.min(6, (payload.bevelSegments || 2) | 0));

  // Precompute contour bounds for normalized [0, 1] UVs
  let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
  for (let i = 0; i < pointCount; i++) {
    const x = contourXY[i * 2];
    const y = contourXY[i * 2 + 1];
    if (x < minX) minX = x;
    if (x > maxX) maxX = x;
    if (y < minY) minY = y;
    if (y > maxY) maxY = y;
  }
  const spanX = Math.max(1e-4, maxX - minX);
  const spanY = Math.max(1e-4, maxY - minY);

  // Build profile rings (front cap -> bevel steps -> back cap)
  const ringCount = bevelSegs > 0 ? (bevelSegs * 2 + 2) : 2;
  const ringOffsets = new Float32Array(ringCount);
  const ringZs = new Float32Array(ringCount);
  const ringNxy = new Float32Array(ringCount);
  const ringNz = new Float32Array(ringCount);

  if (bevelSegs > 0) {
    let idx = 0;
    for (let s = 0; s <= bevelSegs; s++) {
      const a = (s / bevelSegs) * (Math.PI * 0.5);
      ringOffsets[idx] = Math.sin(a) * bevelSize;
      ringZs[idx] = halfDepth + Math.cos(a) * bevelSize;
      ringNxy[idx] = Math.sin(a);
      ringNz[idx] = Math.cos(a);
      idx++;
    }
    for (let s = 0; s <= bevelSegs; s++) {
      const a = (s / bevelSegs) * (Math.PI * 0.5);
      ringOffsets[idx] = Math.cos(a) * bevelSize;
      ringZs[idx] = -halfDepth - Math.sin(a) * bevelSize;
      ringNxy[idx] = Math.cos(a);
      ringNz[idx] = -Math.sin(a);
      idx++;
    }
  } else {
    ringOffsets[0] = 0; ringZs[0] = halfDepth; ringNxy[0] = 1; ringNz[0] = 0;
    ringOffsets[1] = 0; ringZs[1] = -halfDepth; ringNxy[1] = 1; ringNz[1] = 0;
  }

  // Side quad strip + front/back triangle fan caps
  const sideVerts = (ringCount - 1) * pointCount * 4;
  const capVerts = (pointCount + 1) * 2;
  const totalVerts = sideVerts + capVerts;
  const sideIndices = (ringCount - 1) * pointCount * 6;
  const capIndices = pointCount * 6;

  const positions = new Float32Array(totalVerts * 3);
  const normals = new Float32Array(totalVerts * 3);
  const uvs = new Float32Array(totalVerts * 2);
  const indices = new Uint32Array(sideIndices + capIndices);

  let vCursor = 0;
  let iCursor = 0;

  // Front & back cap centers
  const cx = (minX + maxX) * 0.5;
  const cy = (minY + maxY) * 0.5;
  const frontZ = ringZs[0];
  const backZ = ringZs[ringCount - 1];

  const frontCenterIdx = vCursor++;
  positions[frontCenterIdx * 3] = cx;
  positions[frontCenterIdx * 3 + 1] = cy;
  positions[frontCenterIdx * 3 + 2] = frontZ;
  normals[frontCenterIdx * 3 + 2] = 1;
  uvs[frontCenterIdx * 2] = 0.5;
  uvs[frontCenterIdx * 2 + 1] = 0.5;

  const frontRingStart = vCursor;
  for (let i = 0; i < pointCount; i++) {
    const x = contourXY[i * 2];
    const y = contourXY[i * 2 + 1];
    const vi = vCursor++;
    positions[vi * 3] = x;
    positions[vi * 3 + 1] = y;
    positions[vi * 3 + 2] = frontZ;
    normals[vi * 3 + 2] = 1;
    uvs[vi * 2] = (x - minX) / spanX;
    uvs[vi * 2 + 1] = (maxY - y) / spanY;
  }
  for (let i = 0; i < pointCount; i++) {
    const next = (i + 1) % pointCount;
    indices[iCursor++] = frontCenterIdx;
    indices[iCursor++] = frontRingStart + i;
    indices[iCursor++] = frontRingStart + next;
  }

  const backCenterIdx = vCursor++;
  positions[backCenterIdx * 3] = cx;
  positions[backCenterIdx * 3 + 1] = cy;
  positions[backCenterIdx * 3 + 2] = backZ;
  normals[backCenterIdx * 3 + 2] = -1;
  uvs[backCenterIdx * 2] = 0.5;
  uvs[backCenterIdx * 2 + 1] = 0.5;

  const backRingStart = vCursor;
  for (let i = 0; i < pointCount; i++) {
    const x = contourXY[i * 2];
    const y = contourXY[i * 2 + 1];
    const vi = vCursor++;
    positions[vi * 3] = x;
    positions[vi * 3 + 1] = y;
    positions[vi * 3 + 2] = backZ;
    normals[vi * 3 + 2] = -1;
    uvs[vi * 2] = (x - minX) / spanX;
    uvs[vi * 2 + 1] = (maxY - y) / spanY;
  }
  for (let i = 0; i < pointCount; i++) {
    const next = (i + 1) % pointCount;
    indices[iCursor++] = backCenterIdx;
    indices[iCursor++] = backRingStart + next;
    indices[iCursor++] = backRingStart + i;
  }

  // Extruded & beveled walls
  for (let r = 0; r < ringCount - 1; r++) {
    if (isSuperseded(channel, jobId)) return null;
    const offA = ringOffsets[r], zA = ringZs[r], nxyA = ringNxy[r], nzA = ringNz[r];
    const offB = ringOffsets[r + 1], zB = ringZs[r + 1], nxyB = ringNxy[r + 1], nzB = ringNz[r + 1];
    for (let i = 0; i < pointCount; i++) {
      const next = (i + 1) % pointCount;
      const x0 = contourXY[i * 2], y0 = contourXY[i * 2 + 1];
      const x1 = contourXY[next * 2], y1 = contourXY[next * 2 + 1];
      const ex = x1 - x0, ey = y1 - y0;
      const elen = Math.hypot(ex, ey) || 1e-5;
      const nx = ey / elen, ny = -ex / elen;

      const a0 = vCursor++;
      positions[a0 * 3] = x0 + nx * offA; positions[a0 * 3 + 1] = y0 + ny * offA; positions[a0 * 3 + 2] = zA;
      normals[a0 * 3] = nx * nxyA; normals[a0 * 3 + 1] = ny * nxyA; normals[a0 * 3 + 2] = nzA;
      uvs[a0 * 2] = (x0 - minX) / spanX; uvs[a0 * 2 + 1] = r / (ringCount - 1);

      const a1 = vCursor++;
      positions[a1 * 3] = x1 + nx * offA; positions[a1 * 3 + 1] = y1 + ny * offA; positions[a1 * 3 + 2] = zA;
      normals[a1 * 3] = nx * nxyA; normals[a1 * 3 + 1] = ny * nxyA; normals[a1 * 3 + 2] = nzA;
      uvs[a1 * 2] = (x1 - minX) / spanX; uvs[a1 * 2 + 1] = r / (ringCount - 1);

      const b0 = vCursor++;
      positions[b0 * 3] = x0 + nx * offB; positions[b0 * 3 + 1] = y0 + ny * offB; positions[b0 * 3 + 2] = zB;
      normals[b0 * 3] = nx * nxyB; normals[b0 * 3 + 1] = ny * nxyB; normals[b0 * 3 + 2] = nzB;
      uvs[b0 * 2] = (x0 - minX) / spanX; uvs[b0 * 2 + 1] = (r + 1) / (ringCount - 1);

      const b1 = vCursor++;
      positions[b1 * 3] = x1 + nx * offB; positions[b1 * 3 + 1] = y1 + ny * offB; positions[b1 * 3 + 2] = zB;
      normals[b1 * 3] = nx * nxyB; normals[b1 * 3 + 1] = ny * nxyB; normals[b1 * 3 + 2] = nzB;
      uvs[b1 * 2] = (x1 - minX) / spanX; uvs[b1 * 2 + 1] = (r + 1) / (ringCount - 1);

      indices[iCursor++] = a0; indices[iCursor++] = b0; indices[iCursor++] = b1;
      indices[iCursor++] = a0; indices[iCursor++] = b1; indices[iCursor++] = a1;
    }
  }

  return { positions, normals, uvs, indices };
}

/**
 * Off-thread separable box blur + exposure/contrast pixel filter operating directly on
 * a transferred RGBA ArrayBuffer with zero structured-clone copies.
 */
function runPixelFilterJob(jobId, channel, payload) {
  const width = payload.width | 0;
  const height = payload.height | 0;
  const radius = Math.max(0, Math.min(32, (payload.blurRadius || 0) | 0));
  const brightness = typeof payload.brightness === 'number' ? payload.brightness : 0;
  const contrast = typeof payload.contrast === 'number' ? payload.contrast : 1;

  const src = new Uint8ClampedArray(payload.pixelBuffer);
  if (width <= 0 || height <= 0 || src.length < width * height * 4) {
    return src;
  }

  if (radius > 0) {
    const tmp = new Uint8ClampedArray(src.length);
    const invSpan = 1 / (radius * 2 + 1);
    // Horizontal pass
    for (let y = 0; y < height; y++) {
      if ((y & 31) === 0 && isSuperseded(channel, jobId)) return null;
      const rowOff = y * width * 4;
      for (let x = 0; x < width; x++) {
        let r = 0, g = 0, b = 0, a = 0;
        for (let k = -radius; k <= radius; k++) {
          const sx = x + k < 0 ? 0 : (x + k >= width ? width - 1 : x + k);
          const si = rowOff + sx * 4;
          r += src[si]; g += src[si + 1]; b += src[si + 2]; a += src[si + 3];
        }
        const di = rowOff + x * 4;
        tmp[di] = (r * invSpan) | 0;
        tmp[di + 1] = (g * invSpan) | 0;
        tmp[di + 2] = (b * invSpan) | 0;
        tmp[di + 3] = (a * invSpan) | 0;
      }
    }
    // Vertical pass back into src in-place
    for (let y = 0; y < height; y++) {
      if ((y & 31) === 0 && isSuperseded(channel, jobId)) return null;
      for (let x = 0; x < width; x++) {
        let r = 0, g = 0, b = 0, a = 0;
        for (let k = -radius; k <= radius; k++) {
          const sy = y + k < 0 ? 0 : (y + k >= height ? height - 1 : y + k);
          const si = (sy * width + x) * 4;
          r += tmp[si]; g += tmp[si + 1]; b += tmp[si + 2]; a += tmp[si + 3];
        }
        const di = (y * width + x) * 4;
        src[di] = (r * invSpan) | 0;
        src[di + 1] = (g * invSpan) | 0;
        src[di + 2] = (b * invSpan) | 0;
        src[di + 3] = (a * invSpan) | 0;
      }
    }
  }

  if (brightness !== 0 || contrast !== 1) {
    const bShift = brightness * 255;
    for (let i = 0; i < src.length; i += 4) {
      if ((i & 65535) === 0 && isSuperseded(channel, jobId)) return null;
      src[i] = ((src[i] - 128) * contrast + 128 + bShift);
      src[i + 1] = ((src[i + 1] - 128) * contrast + 128 + bShift);
      src[i + 2] = ((src[i + 2] - 128) * contrast + 128 + bShift);
    }
  }

  return src;
}

self.onmessage = function (evt) {
  const msg = evt.data;
  if (!msg || !msg.type) return;
  const channel = msg.channel || 'default';

  if (msg.type === 'cancel') {
    latestJobByChannel[channel] = (latestJobByChannel[channel] || 0) + 1;
    self.postMessage({ type: 'cancelled', channel: channel, jobId: msg.jobId || 0 });
    return;
  }

  const jobId = msg.jobId || 0;
  latestJobByChannel[channel] = jobId;

  try {
    if (msg.type === 'extrude_polygon') {
      const geo = buildExtrudedGeometryJob(jobId, channel, msg);
      if (!geo || isSuperseded(channel, jobId)) {
        self.postMessage({ type: 'cancelled', channel: channel, jobId: jobId });
        return;
      }
      self.postMessage(
        {
          type: 'extrude_polygon_result',
          channel: channel,
          jobId: jobId,
          positionsBuffer: geo.positions.buffer,
          normalsBuffer: geo.normals.buffer,
          uvsBuffer: geo.uvs.buffer,
          indicesBuffer: geo.indices.buffer
        },
        [
          geo.positions.buffer,
          geo.normals.buffer,
          geo.uvs.buffer,
          geo.indices.buffer
        ]
      );
      return;
    }

    if (msg.type === 'pixel_filter') {
      const filtered = runPixelFilterJob(jobId, channel, msg);
      if (!filtered || isSuperseded(channel, jobId)) {
        self.postMessage({ type: 'cancelled', channel: channel, jobId: jobId });
        return;
      }
      self.postMessage(
        {
          type: 'pixel_filter_result',
          channel: channel,
          jobId: jobId,
          width: msg.width,
          height: msg.height,
          pixelBuffer: filtered.buffer
        },
        [filtered.buffer]
      );
      return;
    }

    if (msg.type === 'project_serialize') {
      const jsonStr = JSON.stringify(msg.project || {});
      if (isSuperseded(channel, jobId)) {
        self.postMessage({ type: 'cancelled', channel: channel, jobId: jobId });
        return;
      }
      const bytes = new TextEncoder().encode(jsonStr);
      self.postMessage(
        {
          type: 'project_serialize_result',
          channel: channel,
          jobId: jobId,
          bytesBuffer: bytes.buffer
        },
        [bytes.buffer]
      );
    }
  } catch (err) {
    self.postMessage({
      type: 'error',
      channel: channel,
      jobId: jobId,
      message: (err && err.message) ? err.message : String(err)
    });
  }
};
