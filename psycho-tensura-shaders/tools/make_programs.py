#!/usr/bin/env python3
"""Writes the small program files the game looks for by name.

Each one only says which program it is and pulls in the real code from
shaders/program/. The same set is written three times: for the Overworld
(and any other mod's world) in shaders/, for the Nether in shaders/world-1/
and for the End in shaders/world1/. Run after adding a program; never edit
its output by hand.
"""
import os
import shutil

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'shaders')

# name the game looks for -> (source in program/, extra switch)
GBUFFERS = {
    'gbuffers_basic': 'GB_BASIC',
    'gbuffers_textured': 'GB_PARTICLE',
    'gbuffers_textured_lit': 'GB_PARTICLE',
    'gbuffers_skybasic': 'GB_SKY',
    'gbuffers_skytextured': 'GB_SKY',
    'gbuffers_clouds': 'GB_SKY',
    'gbuffers_terrain': 'GB_TERRAIN',
    'gbuffers_damagedblock': 'GB_DAMAGE',
    'gbuffers_block': 'GB_BLOCK',
    'gbuffers_beaconbeam': 'GB_BEAM',
    'gbuffers_entities': 'GB_ENTITY',
    'gbuffers_entities_translucent': 'GB_ENTITY_CLEAR',
    'gbuffers_block_translucent': 'GB_TRANSLUCENT',
    'gbuffers_armor_glint': 'GB_GLINT',
    'gbuffers_spidereyes': 'GB_EYES',
    'gbuffers_hand': 'GB_HAND',
    'gbuffers_hand_water': 'GB_TRANSLUCENT',
    'gbuffers_weather': 'GB_WEATHER',
    'gbuffers_water': 'GB_WATER',
}
PASSES = ['shadow', 'deferred', 'composite', 'composite1', 'composite2', 'composite3', 'final']
WORLDS = {'': None, 'world-1': 'NETHER', 'world1': 'END'}


def write(folder, name, source, switches):
    for half, mark in (('vsh', 'VSH'), ('fsh', 'FSH')):
        lines = ['#version 330 compatibility', '#define ' + mark]
        lines += ['#define ' + s for s in switches if s]
        lines.append('#include "/program/%s.glsl"' % source)
        with open(os.path.join(folder, '%s.%s' % (name, half)), 'w') as out:
            out.write('\n'.join(lines) + '\n')


for world, switch in WORLDS.items():
    folder = os.path.join(ROOT, world)
    if world:
        shutil.rmtree(folder, ignore_errors=True)
        os.makedirs(folder)
    else:
        for old in os.listdir(folder):
            if old.endswith(('.vsh', '.fsh')):
                os.remove(os.path.join(folder, old))
    for name, kind in GBUFFERS.items():
        write(folder, name, 'gbuffers', [kind, switch])
    for name in PASSES:
        if name == 'shadow' and world:
            continue   # no sun there, so no shadow picture
        write(folder, name, name, [switch])
print('programs written')
