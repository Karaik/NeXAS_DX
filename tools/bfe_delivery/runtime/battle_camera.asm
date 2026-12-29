; Additional entry points of the same read-only .roster page.
; Keep control state in the game's normal plug-in banks. Never multiply a
; previously modified scale or change the physical frame, map or actor data.
;
; Live IDs 311 distance group, 312 wide, 313 wider, 314 airborne.
; Only the ordinary Hell and Survival battle pairs are eligible. Menu, ES,
; rehearsal, playback, equipment preview and the opening script use native framing.
; Returns CF=1 with EDX = live player. Callers preserve the original registers.
camera_battle:
    cmp byte ptr [0x86cd23], 0
    jne camera_inactive
    cmp dword ptr [0x86cd24], 0
    jne camera_inactive
    cmp byte ptr [0x870c9d], 0
    jne camera_inactive
    mov edx, [0x86ce14]
    test edx, edx
    jz camera_inactive
    cmp dword ptr [0x86cd5c], 4
    jne camera_survival
    cmp dword ptr [0x86cd58], 6
    jne camera_inactive
    cmp dword ptr [edx + 0x100], 0
    jne camera_inactive
    cmp byte ptr [0x870c9c], 1
    jne camera_inactive
    jmp camera_follow
camera_survival:
    cmp dword ptr [0x86cd5c], 1
    jne camera_inactive
    cmp dword ptr [0x86cd58], 3
    jne camera_inactive
    ; Survival begins recording before its drop-in. CSurvival::phase 1
    ; owns that shot, then 601080 returns phase 2 for player control.
    cmp dword ptr [edx + 0x100], 2
    jne camera_inactive
camera_follow:
    mov edx, [0x86cf88]
    test edx, edx
    jz camera_inactive
    cmp dword ptr [edx + 0x161c], 0
    jle camera_inactive
    cmp dword ptr [0x86cf7c], 0
    je camera_inactive
    stc
    ret
camera_inactive:
    clc
    ret

; 45CB4E: ESI is the new native target after its original clamps. Reproduce
; the instantaneous branch and leave the game's per-tick easing undisturbed.
camera_distance:
    cmp byte ptr [esp + 0x10], bl
    jne camera_instant
    test byte ptr [0x8755c0], 4
    jz camera_normal
    cmp dword ptr [edi + 0x124], 0
    jg camera_normal
    push edx
    call camera_battle
    pop edx
    jnc camera_normal
    ; 84 by 63 tiles, each 16 pixels. Leave a margin for the scrolling seam.
    ; The two floors keep both options distinct when the native target hits 192.
    test byte ptr [0x8755c8], 4
    jnz camera_wider
    test byte ptr [0x8755c4], 4
    jz camera_normal
    lea esi, [esi + esi * 2]
    shr esi, 2
    cmp esi, 176
    jae camera_normal
    mov esi, 176
    jmp camera_normal
camera_wider:
    lea esi, [esi + esi * 4]
    shr esi, 3
    cmp esi, 160
    jae camera_normal
    mov esi, 160
camera_normal:
    jmp 0x45cb54
camera_instant:
    jmp 0x45cba9

; Both exits of the ordinary Y clamp (446638 / 446652) have ESI = final
; center and EAX = half view height. The renderer uses Y - Z for actors.
; Correct only the returned view, after the map clamp. A second clamp to the
; map would lose the player again near its northern edge.
camera_airborne:
    test byte ptr [0x8755cc], 4
    jz camera_y_native
    ; Keep the self framing active during temporary combo close-ups too.
    ; At the native maximum 1024 the half-height is 76800/1024 = 75.
    cmp eax, 75
    jb camera_y_native
    cmp eax, 480
    ja camera_y_native
    push edx
    push ecx
    call camera_battle
    jnc camera_y_skip
    mov ecx, [edx + 0xa8]
    test ecx, ecx
    jle camera_y_skip
    ; Center band covers 150..450 on the 600-high playfield. Ease in near the
    ; ground. A fixed cap of 2*Z can still lose the pilot during a long launch
    ; when the camera is looking at a different target across the arena.
    mov edx, [edx + 0xa4]
    sub edx, ecx
    sub edx, esi
    cmp ecx, 512
    jae camera_full_range
    push edx
    lea edx, [ecx + 64]
    imul ecx, edx
    shr ecx, 5
    pop edx
    jmp camera_band
camera_full_range:
    mov ecx, 0x7fffffff
camera_band:
    shr eax, 1
    test edx, edx
    jg camera_lower
    add edx, eax
    jns camera_y_skip
    neg ecx
    cmp edx, ecx
    jge camera_y_shift
    mov edx, ecx
    jmp camera_y_shift
camera_lower:
    sub edx, eax
    jle camera_y_skip
    cmp edx, ecx
    jle camera_y_shift
    mov edx, ecx
camera_y_shift:
    lea eax, [esi + edx - 300]
    pop ecx
    pop edx
    ret
camera_y_skip:
    pop ecx
    pop edx
camera_y_native:
    lea eax, [esi - 300]
    ret
