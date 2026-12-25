# Product Charter & Studio Catalog

## Identity and vision
**AKI CREATIVE STUDIO** is an Android-first, expandable professional creative-production platform with a NEXUS dark studio experience and hybrid on-device/optional-cloud AI. Its core promise is **one creative document, one timeline/composition system, multiple specialized engines**.

The product aims to let creators plan, design, edit, animate, composite, simulate, sound-design, generate, and deliver work without fragmenting projects across unrelated tools.

## Users and outcomes
Target users include independent creators, video editors, motion designers, animators, small production teams, educators, product advertisers and advanced mobile creators. Success means users can create, save, reopen, edit, preview, recover and export representative projects with correct timing, audio sync, effect fidelity and dependency handling on a documented set of qualified devices.

## The 17 studios
| # | Studio | Responsibility |
|---|---|---|
| 1 | Creative Workspace | Project hub, media browser, viewer, timeline, inspector, project health |
| 2 | Professional Video Editor | Multitrack video editing, trim, transitions, retiming, proxies and sync |
| 3 | Motion Graphics Studio | Animated titles, kinetic typography, graphic systems and layouts |
| 4 | 2D Animation Studio | Frame/vector/rigged 2D animation |
| 5 | 3D Production Studio | Scenes, models, cameras, lights, materials and animation |
| 6 | Visual Effects Studio | Particles, simulation-assisted effects, tracking and cleanup |
| 7 | Compositing Studio | Layer/node compositing, masks, mattes, keying and integration |
| 8 | AI Creative Studio | Creative Director, storyboard, image/video/scene assistance |
| 9 | Live Action Studio | Capture/import, production metadata, takes and shots |
| 10 | Motion Capture Studio | Capture/import, tracking, retargeting and cleanup |
| 11 | Green Screen Studio | Chroma/luma keying, spill suppression and matte refinement |
| 12 | Color Grading Studio | Correction, scopes, looks, color management and HDR qualification |
| 13 | Audio Production Studio | Recording, editing, mixing, sound design and voiceover |
| 14 | Template Studio | Create, edit, validate and package templates |
| 15 | Creative Asset Library | Fonts, footage, images, audio, models, materials and presets |
| 16 | Export & Delivery Studio | Render queue, output profiles, validation and handoff |
| 17 | Professional Advertisement Studio | Image-to-ad, product visualization, storyboard, brand kits and campaign formats |

A proposed top-level navigation groups workflows into Create, Animate, Design, Effects, Advertise, AI Lab, Audio, Automate, Manage and Deliver; these environments do not replace the 17 studios.

## Shared capability contract
Every studio reads/writes the shared document through validated domain operations; preserves IDs, timebase, source references and undo semantics; declares dependencies and capability requirements; distinguishes preview from final render; and reports unsupported/degraded features rather than silently dropping them.

## Scope boundaries
Core local editing must work offline. Paid cloud infrastructure, mandatory provider accounts, automatic uploads, unrestricted native plugins, publishing and production integrations are not assumed. Those require separate authorization.
