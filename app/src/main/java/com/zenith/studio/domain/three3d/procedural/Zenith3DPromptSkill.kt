package com.zenith.studio.domain.three3d.procedural

data class PromptStarterPreset(
    val id: String,
    val label: String,
    val promptBody: String
)

data class BuiltInProcedural3DPreset(
    val id: String,
    val name: String,
    val category: String,
    val subtitle: String,
    val sourceCode: String
)

/**
 * Built-in verbatim AI Prompt Skill template, quick starter chips, and studio-grade
 * 100%-offline built-in procedural Three.js 3D models.
 */
object Zenith3DPromptSkill {

    val PROMPT_STARTER_PRESETS: List<PromptStarterPreset> = listOf(
        PromptStarterPreset(
            id = "retro_crt_tv",
            label = "Retro CRT TV",
            promptBody = "A chunky 1990s beige-and-charcoal studio CRT television monitor with chamfered bezel, curved 4:3 crtGlass screen mockup slot with screen light spill, rotary tuning dials, vented top grill, tactile power button with glowing green LED, and speaker slats."
        ),
        PromptStarterPreset(
            id = "highway_billboard",
            label = "Highway Billboard",
            promptBody = "An industrial highway steel monopole billboard with welded I-beam mast, catwalk safety grating, 4 overhead LED floodlights, bolted perimeter frame, and a wide 16:9 backlitBillboard mockup slot for poster artwork."
        ),
        PromptStarterPreset(
            id = "smartphone_mockup",
            label = "Smartphone Mockup",
            promptBody = "A flagship titanium-framed smartphone with rounded edges, machined side buttons, triple-lens camera island on the rear, metallic chamfer rings, and a tall 9:19.5 emissiveScreen mockup slot with glass clearcoat glare."
        ),
        PromptStarterPreset(
            id = "handheld_retro_console",
            label = "Handheld Retro Console",
            promptBody = "A nostalgic pocket handheld retro game console with translucent indigo shell, matte D-pad, glossy A/B action buttons, angled speaker slots, glowing battery LED, and a 4:3 crtGlass game display mockup slot with spill light."
        ),
        PromptStarterPreset(
            id = "modern_studio_monitor",
            label = "Modern Studio Monitor",
            promptBody = "An ultra-thin anodized aluminum pro studio display on a sculpted CNC-machined L-stand with ultra-narrow dark bezel, chin accent, and a crisp 16:9 emissiveScreen mockup slot with subtle desk light spill."
        )
    )

    /**
     * Verbatim copyable prompt skill template for external LLMs (ChatGPT, Claude, Gemini, etc.).
     */
    const val VERBATIM_PROMPT_SKILL_TEMPLATE: String = """# ZENITH STUDIO — PROCEDURAL THREE.JS 3D MODEL & MOCKUP SKILL (v1)

You are a Senior 3D Technical Artist writing a self-contained procedural Three.js module for **Zenith Studio** (an offline Android/Web graphic design studio).

## STRICT CONTRACT (DO NOT VIOLATE)
1. Output **ONLY ONE JavaScript code block** defining a single function:
   `function createZenithModel(THREE, helpers) { ... }`
2. **100% OFFLINE & ZERO IMPORTS:**
   - Do NOT use `import`, `export`, `fetch`, `http://`, `https://`, `TextureLoader`, `GLTFLoader`, `WebGLRenderer`, `Scene`, `Camera`, `requestAnimationFrame`, `setTimeout`, or `setInterval`.
   - Zenith Studio provides `THREE` and `helpers`, handles the camera, studio lighting, shadows, reflections, and PNG export automatically.
3. **REALISTIC PROPORTIONS, BEVELS & MATERIALS:**
   - Never build crude single-box shapes. Compose multi-part hero geometry: outer chassis, bezels, recessed panels, buttons, vents, stands, cables, bolts, lenses, and rubber feet.
   - Use `helpers.makeRoundedBoxGeometry(w, h, d, radius, smoothness)` for sleek chamfers.
   - ALWAYS apply procedural PBR textures (`map`, `roughnessMap`, `bumpMap`) using `helpers.makeNoiseTexture(preset, options)` and `helpers.createCanvasTexture(w, h, drawFn)` so plastics, metals, wood, screens, and decals look photorealistic (never flat untextured colors).
   - Keep total triangles under 100,000. Rest the bottom of the model near `y = 0` facing `+Z`.
4. **UNIVERSAL MOCKUP SURFACE SLOTS (REQUIRED FOR ANY SCREEN / DISPLAY / SIGN / LABEL / PACKAGING):**
   - For every surface where the user can place their own graphic (monitor screen, TV/CRT glass, billboard panel, phone display, retro console screen, bottle label, poster frame, box front):
     - Create its material with `helpers.createMockupMaterial({ surfaceType, aspect, label })`.
     - Supported `surfaceType`: `'emissiveScreen' | 'backlitBillboard' | 'mattePrint' | 'glossyLabel' | 'crtGlass'`.
     - Ensure clean `0..1` non-inverted UVs facing outward (`+Z` for front screens).
     - For glowing screens/billboards, attach an optional `THREE.PointLight` in front of the screen as `spillLight` so Zenith Studio dynamically tints nearby bezels/stands with the user's uploaded artwork!
5. **RETURN OBJECT SHAPE:**
```js
return {
  meta: { name: "Model Name", category: "Electronics | Signage | Packaging | Retro | Props", description: "..." },
  group, // THREE.Group containing all meshes
  mockupSlots: [
    { id: "main_screen", label: "Main Display", mesh: screenMesh, material: screenMat, surfaceType: "emissiveScreen", aspect: 16 / 9, spillLight }
  ],
  customControls: [
    { id: "bodyColor", label: "Body Color", type: "color", value: "#22262E", onChange: (hex) => bodyMat.color.set(hex) },
    { id: "powerLed", label: "Power LED", type: "toggle", value: true, onChange: (on) => { ledMat.emissiveIntensity = on ? 2.5 : 0; } }
  ],
  lights: [
    { id: "ledGlow", label: "Power LED Glow", light: ledPointLight }
  ]
};
```

## MY 3D MODEL REQUEST:
[Describe the object you want here — e.g., "A 1990s beige studio CRT television with chunky bevels, speaker vents, dials, power LED, and a curved 4:3 screen mockup slot"]"""

    fun buildPromptWithRequest(requestText: String): String {
        val cleaned = requestText.trim()
        if (cleaned.isEmpty()) return VERBATIM_PROMPT_SKILL_TEMPLATE
        return VERBATIM_PROMPT_SKILL_TEMPLATE.replace(
            "[Describe the object you want here — e.g., \"A 1990s beige studio CRT television with chunky bevels, speaker vents, dials, power LED, and a curved 4:3 screen mockup slot\"]",
            cleaned
        )
    }

    val BUILT_IN_PRESETS: List<BuiltInProcedural3DPreset> = listOf(
        BuiltInProcedural3DPreset(
            id = "retro_crt_monitor",
            name = "Retro CRT Monitor",
            category = "Retro",
            subtitle = "4:3 CRT Glass + Screen Spill + Power LED",
            sourceCode = RETRO_CRT_MONITOR_CODE
        ),
        BuiltInProcedural3DPreset(
            id = "highway_billboard",
            name = "Highway Billboard",
            category = "Signage",
            subtitle = "16:9 Backlit Billboard + Overhead Floodlights",
            sourceCode = HIGHWAY_BILLBOARD_CODE
        ),
        BuiltInProcedural3DPreset(
            id = "modern_studio_monitor",
            name = "Modern Studio Monitor",
            category = "Electronics",
            subtitle = "16:9 Emissive Display + CNC Aluminum Stand",
            sourceCode = MODERN_STUDIO_MONITOR_CODE
        )
    )

    private const val RETRO_CRT_MONITOR_CODE: String = """function createZenithModel(THREE, helpers) {
  const group = new THREE.Group();

  const shellTex = helpers.makeNoiseTexture('mattePlastic', { baseColor: '#D6CEBC', contrast: 0.14 });
  const darkTrimTex = helpers.makeNoiseTexture('mattePlastic', { baseColor: '#25282E', contrast: 0.18 });
  const metalTex = helpers.makeNoiseTexture('brushedMetal', { baseColor: '#9098A4', contrast: 0.22 });

  const bodyMat = new THREE.MeshStandardMaterial({
    color: '#D8D0BE',
    map: shellTex,
    roughness: 0.58,
    metalness: 0.06
  });
  const bezelMat = new THREE.MeshStandardMaterial({
    color: '#262A32',
    map: darkTrimTex,
    roughness: 0.45,
    metalness: 0.14
  });
  const metalMat = new THREE.MeshStandardMaterial({
    color: '#A5AEBC',
    map: metalTex,
    roughness: 0.30,
    metalness: 0.82
  });
  const ledMat = new THREE.MeshStandardMaterial({
    color: '#19FF7A',
    emissive: '#19FF7A',
    emissiveIntensity: 2.6,
    roughness: 0.2,
    metalness: 0.1
  });

  // Main front housing
  const mainBody = new THREE.Mesh(helpers.makeRoundedBoxGeometry(2.55, 2.05, 1.35, 0.12, 3), bodyMat);
  mainBody.position.set(0, 1.24, 0.08);
  group.add(mainBody);

  // Rear CRT tube taper housing
  const rearHousing = new THREE.Mesh(helpers.makeRoundedBoxGeometry(1.92, 1.52, 0.92, 0.12, 3), bodyMat);
  rearHousing.position.set(0, 1.28, -0.96);
  group.add(rearHousing);

  // Pedestal swivel stand + rubber foot ring
  const neck = new THREE.Mesh(new THREE.CylinderGeometry(0.46, 0.58, 0.22, 24), bezelMat);
  neck.position.set(0, 0.18, 0.04);
  group.add(neck);

  const footBase = new THREE.Mesh(helpers.makeRoundedBoxGeometry(1.72, 0.11, 1.24, 0.04, 2), bezelMat);
  footBase.position.set(0, 0.055, 0.10);
  group.add(footBase);

  // Front recessed bezel frame (4 rails around CRT glass)
  const bezelFrame = new THREE.Mesh(helpers.makeRoundedBoxGeometry(2.26, 1.66, 0.14, 0.07, 2), bezelMat);
  bezelFrame.position.set(0, 1.34, 0.72);
  group.add(bezelFrame);

  // CRT 4:3 Mockup Screen Surface
  const screenMat = helpers.createMockupMaterial({
    surfaceType: 'crtGlass',
    aspect: 4 / 3,
    label: 'CRT 4:3 Display'
  });
  const screenMesh = new THREE.Mesh(new THREE.PlaneGeometry(1.92, 1.44, 12, 12), screenMat);
  screenMesh.position.set(0, 1.34, 0.805);
  group.add(screenMesh);

  // Dynamic screen spill light tinted by uploaded artwork
  const spillLight = new THREE.PointLight('#55DDFF', 1.5, 4.5);
  spillLight.position.set(0, 1.34, 1.35);
  group.add(spillLight);

  // Lower control chin + rotary knobs + power LED + speaker grill
  const chinPlate = new THREE.Mesh(helpers.makeRoundedBoxGeometry(2.22, 0.26, 0.08, 0.02, 2), bezelMat);
  chinPlate.position.set(0, 0.38, 0.75);
  group.add(chinPlate);

  for (let i = 0; i < 6; i++) {
    const slat = new THREE.Mesh(new THREE.BoxGeometry(0.56, 0.024, 0.04), bodyMat);
    slat.position.set(-0.70, 0.30 + i * 0.036, 0.79);
    group.add(slat);
  }

  for (let k = 0; k < 2; k++) {
    const knob = new THREE.Mesh(new THREE.CylinderGeometry(0.068, 0.074, 0.08, 20), metalMat);
    knob.rotation.x = Math.PI / 2;
    knob.position.set(0.32 + k * 0.22, 0.38, 0.80);
    group.add(knob);
  }

  const powerBtn = new THREE.Mesh(helpers.makeRoundedBoxGeometry(0.14, 0.10, 0.08, 0.02, 2), metalMat);
  powerBtn.position.set(0.88, 0.38, 0.79);
  group.add(powerBtn);

  const ledMesh = new THREE.Mesh(new THREE.SphereGeometry(0.026, 12, 12), ledMat);
  ledMesh.position.set(0.74, 0.38, 0.80);
  group.add(ledMesh);

  const ledPointLight = new THREE.PointLight('#19FF7A', 0.65, 1.4);
  ledPointLight.position.set(0.74, 0.38, 0.94);
  group.add(ledPointLight);

  // Top cooling vent slats
  for (let v = 0; v < 7; v++) {
    const vent = new THREE.Mesh(new THREE.BoxGeometry(1.55, 0.025, 0.055), bezelMat);
    vent.position.set(0, 2.275, -0.35 + v * 0.12);
    group.add(vent);
  }

  return {
    meta: {
      name: 'Retro CRT Monitor',
      category: 'Retro',
      description: 'Chunky 1990s studio CRT television with 4:3 CRT glass mockup slot, rotary dials, cooling vents, and glowing power LED.'
    },
    group,
    mockupSlots: [
      {
        id: 'crt_screen',
        label: 'CRT 4:3 Display',
        mesh: screenMesh,
        material: screenMat,
        surfaceType: 'crtGlass',
        aspect: 4 / 3,
        spillLight
      }
    ],
    customControls: [
      {
        id: 'chassisColor',
        label: 'Chassis Color',
        type: 'color',
        value: '#D8D0BE',
        onChange: (hex) => bodyMat.color.set(hex)
      },
      {
        id: 'bezelColor',
        label: 'Bezel Trim',
        type: 'color',
        value: '#262A32',
        onChange: (hex) => bezelMat.color.set(hex)
      },
      {
        id: 'powerLed',
        label: 'Power LED',
        type: 'toggle',
        value: true,
        onChange: (on) => {
          ledMat.emissiveIntensity = on ? 2.6 : 0.0;
          ledPointLight.intensity = on ? 0.65 : 0.0;
        }
      }
    ],
    lights: [
      { id: 'power_led', label: 'Power LED Glow', light: ledPointLight }
    ]
  };
}"""

    private const val HIGHWAY_BILLBOARD_CODE: String = """function createZenithModel(THREE, helpers) {
  const group = new THREE.Group();

  const steelTex = helpers.makeNoiseTexture('brushedMetal', { baseColor: '#4A525E', contrast: 0.24 });
  const concreteTex = helpers.makeNoiseTexture('concrete', { baseColor: '#7B7F86', contrast: 0.28 });

  const steelMat = new THREE.MeshStandardMaterial({
    color: '#4E5663',
    map: steelTex,
    roughness: 0.42,
    metalness: 0.78
  });
  const trimMat = new THREE.MeshStandardMaterial({
    color: '#20242C',
    map: steelTex,
    roughness: 0.38,
    metalness: 0.65
  });
  const concreteMat = new THREE.MeshStandardMaterial({
    color: '#7E828A',
    map: concreteTex,
    roughness: 0.88,
    metalness: 0.04
  });
  const bulbMat = new THREE.MeshStandardMaterial({
    color: '#FFF4D6',
    emissive: '#FFE8B0',
    emissiveIntensity: 3.0,
    roughness: 0.15,
    metalness: 0.1
  });

  // Concrete anchor plinth
  const plinth = new THREE.Mesh(helpers.makeRoundedBoxGeometry(0.95, 0.22, 0.95, 0.04, 2), concreteMat);
  plinth.position.set(0, 0.11, 0);
  group.add(plinth);

  // Heavy cylindrical steel monopole column
  const mast = new THREE.Mesh(new THREE.CylinderGeometry(0.20, 0.25, 2.05, 24), steelMat);
  mast.position.set(0, 1.18, -0.05);
  group.add(mast);

  // Rear horizontal cross-girder
  const girder = new THREE.Mesh(helpers.makeRoundedBoxGeometry(3.2, 0.24, 0.24, 0.03, 2), steelMat);
  girder.position.set(0, 2.15, -0.14);
  group.add(girder);

  // Billboard backing cabinet
  const boardCabinet = new THREE.Mesh(helpers.makeRoundedBoxGeometry(3.55, 2.05, 0.22, 0.04, 2), trimMat);
  boardCabinet.position.set(0, 2.28, 0.04);
  group.add(boardCabinet);

  // Front catwalk platform + safety railing
  const catwalk = new THREE.Mesh(new THREE.BoxGeometry(3.45, 0.06, 0.34), steelMat);
  catwalk.position.set(0, 1.16, 0.32);
  group.add(catwalk);

  const railBar = new THREE.Mesh(new THREE.BoxGeometry(3.45, 0.035, 0.035), steelMat);
  railBar.position.set(0, 1.46, 0.48);
  group.add(railBar);

  for (let p = -3; p <= 3; p++) {
    const post = new THREE.Mesh(new THREE.BoxGeometry(0.035, 0.32, 0.035), steelMat);
    post.position.set(p * 0.54, 1.32, 0.48);
    group.add(post);
  }

  // 16:9 Backlit Billboard Mockup Surface
  const billboardMat = helpers.createMockupMaterial({
    surfaceType: 'backlitBillboard',
    aspect: 16 / 9,
    label: 'Billboard Artwork (16:9)'
  });
  const billboardMesh = new THREE.Mesh(new THREE.PlaneGeometry(3.32, 1.86), billboardMat);
  billboardMesh.position.set(0, 2.28, 0.165);
  group.add(billboardMesh);

  // Dynamic billboard artwork light spill
  const spillLight = new THREE.PointLight('#FFEECC', 1.4, 5.5);
  spillLight.position.set(0, 2.28, 0.85);
  group.add(spillLight);

  // 3 Overhead LED floodlight arms + lamps
  const floodLights = [];
  const xs = [-1.1, 0, 1.1];
  for (let i = 0; i < xs.length; i++) {
    const x = xs[i];
    const arm = new THREE.Mesh(new THREE.BoxGeometry(0.05, 0.05, 0.56), trimMat);
    arm.position.set(x, 3.36, 0.34);
    group.add(arm);

    const hood = new THREE.Mesh(helpers.makeRoundedBoxGeometry(0.28, 0.10, 0.18, 0.02, 2), trimMat);
    hood.position.set(x, 3.34, 0.62);
    hood.rotation.x = 0.45;
    group.add(hood);

    const bulb = new THREE.Mesh(new THREE.BoxGeometry(0.22, 0.04, 0.11), bulbMat);
    bulb.position.set(x, 3.30, 0.62);
    bulb.rotation.x = 0.45;
    group.add(bulb);

    const fl = new THREE.PointLight('#FFF1D0', 1.15, 4.2);
    fl.position.set(x, 3.12, 0.66);
    group.add(fl);
    floodLights.push({ id: 'flood_' + i, label: 'Floodlight ' + (i + 1), light: fl });
  }

  return {
    meta: {
      name: 'Highway Billboard',
      category: 'Signage',
      description: 'Industrial steel monopole billboard with catwalk grating, overhead floodlights, and 16:9 backlit poster mockup slot.'
    },
    group,
    mockupSlots: [
      {
        id: 'billboard_poster',
        label: 'Billboard Artwork (16:9)',
        mesh: billboardMesh,
        material: billboardMat,
        surfaceType: 'backlitBillboard',
        aspect: 16 / 9,
        spillLight
      }
    ],
    customControls: [
      {
        id: 'steelColor',
        label: 'Steel Structure',
        type: 'color',
        value: '#4E5663',
        onChange: (hex) => steelMat.color.set(hex)
      },
      {
        id: 'frameColor',
        label: 'Perimeter Frame',
        type: 'color',
        value: '#20242C',
        onChange: (hex) => trimMat.color.set(hex)
      },
      {
        id: 'floodPower',
        label: 'Overhead Floodlights',
        type: 'toggle',
        value: true,
        onChange: (on) => {
          bulbMat.emissiveIntensity = on ? 3.0 : 0.0;
          floodLights.forEach((f) => { f.light.intensity = on ? 1.15 : 0.0; });
        }
      }
    ],
    lights: floodLights
  };
}"""

    private const val MODERN_STUDIO_MONITOR_CODE: String = """function createZenithModel(THREE, helpers) {
  const group = new THREE.Group();

  const aluTex = helpers.makeNoiseTexture('brushedMetal', { baseColor: '#C8D0DA', contrast: 0.16 });
  const darkAluTex = helpers.makeNoiseTexture('brushedMetal', { baseColor: '#191C22', contrast: 0.14 });

  const aluminumMat = new THREE.MeshStandardMaterial({
    color: '#CCD4DF',
    map: aluTex,
    roughness: 0.26,
    metalness: 0.88
  });
  const bezelMat = new THREE.MeshStandardMaterial({
    color: '#14171D',
    map: darkAluTex,
    roughness: 0.22,
    metalness: 0.45
  });

  // CNC-machined foot plate
  const foot = new THREE.Mesh(helpers.makeRoundedBoxGeometry(1.18, 0.045, 0.86, 0.02, 2), aluminumMat);
  foot.position.set(0, 0.0225, 0.04);
  group.add(foot);

  // Sculpted angled stand column
  const column = new THREE.Mesh(helpers.makeRoundedBoxGeometry(0.28, 1.05, 0.075, 0.02, 2), aluminumMat);
  column.position.set(0, 0.56, -0.18);
  column.rotation.x = 0.14;
  group.add(column);

  // Rear VESA hinge hub
  const hinge = new THREE.Mesh(helpers.makeRoundedBoxGeometry(0.42, 0.36, 0.12, 0.03, 2), aluminumMat);
  hinge.position.set(0, 1.24, -0.11);
  group.add(hinge);

  // Ultra-thin aluminum chassis backplate
  const backShell = new THREE.Mesh(helpers.makeRoundedBoxGeometry(3.16, 1.84, 0.085, 0.03, 3), aluminumMat);
  backShell.position.set(0, 1.48, -0.02);
  group.add(backShell);

  // Front glass bezel frame
  const frontBezel = new THREE.Mesh(helpers.makeRoundedBoxGeometry(3.12, 1.80, 0.035, 0.02, 2), bezelMat);
  frontBezel.position.set(0, 1.48, 0.025);
  group.add(frontBezel);

  // Crisp 16:9 Emissive Display Mockup Surface
  const displayMat = helpers.createMockupMaterial({
    surfaceType: 'emissiveScreen',
    aspect: 16 / 9,
    label: 'Studio 5K Display'
  });
  const displayMesh = new THREE.Mesh(new THREE.PlaneGeometry(2.96, 1.66), displayMat);
  displayMesh.position.set(0, 1.48, 0.048);
  group.add(displayMesh);

  // Subtle webcam dot
  const camDot = new THREE.Mesh(new THREE.CylinderGeometry(0.016, 0.016, 0.01, 14), aluminumMat);
  camDot.rotation.x = Math.PI / 2;
  camDot.position.set(0, 2.345, 0.045);
  group.add(camDot);

  // Dynamic screen spill light
  const spillLight = new THREE.PointLight('#66B8FF', 1.35, 4.5);
  spillLight.position.set(0, 1.48, 0.88);
  group.add(spillLight);

  return {
    meta: {
      name: 'Modern Studio Monitor',
      category: 'Electronics',
      description: 'Anodized CNC aluminum pro display with ultra-narrow bezel and 16:9 emissive mockup screen.'
    },
    group,
    mockupSlots: [
      {
        id: 'studio_display',
        label: 'Studio 5K Display',
        mesh: displayMesh,
        material: displayMat,
        surfaceType: 'emissiveScreen',
        aspect: 16 / 9,
        spillLight
      }
    ],
    customControls: [
      {
        id: 'chassisFinish',
        label: 'Aluminum Finish',
        type: 'color',
        value: '#CCD4DF',
        onChange: (hex) => aluminumMat.color.set(hex)
      },
      {
        id: 'bezelFinish',
        label: 'Bezel Color',
        type: 'color',
        value: '#14171D',
        onChange: (hex) => bezelMat.color.set(hex)
      }
    ],
    lights: []
  };
}"""
}
