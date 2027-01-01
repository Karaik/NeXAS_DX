; CEventHit::Read (63F630) puts the armor multiplier at +28h. Three
; reserved values are emitted only by TrueStrikes. Do not turn a normal
; hit into a throw: that also forces the victim's grab state, animation
; and ownership, and prohibits a second target.
;
; 622FE1: ESI = victim, EDI = final damage. Keep the original damage and
; reaction. A tagged hit consumes all three armor sources without the
; ordinary partial-block damage reduction. The game updates its own HUD.
true_break:
    mov dword ptr [esp + 0x20], 1
    mov edx, [esp + 0x18]
    cmp dword ptr [edx + 0x28], -0x4e58
    je break_armor
    cmp dword ptr [edx + 0x28], -0x4e59
    je break_armor
    cmp dword ptr [edx + 0x28], -0x4e5a
    je break_armor
    jmp 0x622fe9
break_armor:
    xor edx, edx
    mov [esi + 0x193c], edx
    mov [esi + 0x1940], edx
    mov [esi + 0x1944], edx
    mov [esp + 0x48], edx
    mov ebx, [esp + 0x34]
    jmp 0x6230c9

; 62387B runs once per struck unit, after damage and before hit reaction.
; Only the empowered shoulder draws a victim in. 60C760 takes world pixels,
; applies the terrain floor, synchronizes fixed-point and displayed position,
; and recomputes render order. Use the attacker's actual facing, not the
; direction of the first opponent, so all victims share the same anchor.
true_gather:
    mov edx, [esp + 0x18]
    cmp dword ptr [edx + 0x28], -0x4e59
    je gather_victim
    cmp dword ptr [edx + 0x28], -0x4e5a
    jne gather_done
gather_victim:
    mov edx, [esp + 0x1ec]
    mov edx, [edx]
    cmp edx, esi
    je gather_done
    pushad
    mov ebx, edx
    call strike_anchor
    push dword ptr [ebx + 0xa8]
    push ecx
    push edx
    mov ecx, esi
    call 0x60c760
    popad
gather_done:
    mov ecx, [esp + 0x20]
    mov edx, [esp + 0x1f0]
    jmp 0x623886

; EBX = attacking pilot, EDX:ECX = point 48 world units ahead.
; Both radii pull to the same point so the same straight punch can connect.
strike_anchor:
    mov eax, [ebx + 0x16b4]
    shl eax, 6
    cdq
    mov ecx, 360
    idiv ecx
    and eax, 0xffff
    imul edx, dword ptr [eax*4 + 0x8b9a68], 48
    imul ecx, dword ptr [eax*4 + 0x879a68], 48
    sar edx, 10
    sar ecx, 10
    add edx, [ebx + 0xa0]
    add ecx, [ebx + 0xa4]
    ret

; 64C3D0 has already checked team, invulnerability, duplicates and hit
; count. Only replace the geometry call for the powered shoulder against
; a mecha. All other attacks and the projectile/map paths stay native.
; The three arguments are references to attacker, victim, then impact XYZ.
true_sphere:
    mov eax, [ecx + 4]
    cmp dword ptr [eax + 0x28], -0x4e59
    je windup_radius
    cmp dword ptr [eax + 0x28], -0x4e5a
    jne native_geometry
    push ebx
    mov ebx, 720
    jmp test_radius
native_geometry:
    jmp 0x64b000
windup_radius:
    push ebx
    mov ebx, 240
test_radius:
    push esi
    push edi
    mov esi, [esp + 16]
    mov edi, [esp + 20]
    mov esi, [esi]
    mov edi, [edi]
    cmp esi, edi
    je sphere_miss
    ; World space, not screen Y-Z. Reject a distant axis before squaring.
    xor ecx, ecx
    mov edx, 0xa0
sphere_axis:
    mov eax, [esi + edx]
    sub eax, [edi + edx]
    test eax, eax
    jns axis_magnitude
    neg eax
axis_magnitude:
    cmp eax, ebx
    ja sphere_miss
    imul eax, eax
    add ecx, eax
    add edx, 4
    cmp edx, 0xac
    jb sphere_axis
    imul ebx, ebx
    cmp ecx, ebx
    ja sphere_miss
    mov edx, [esp + 24]
    test edx, edx
    jz sphere_hit
    mov eax, [edi + 0xa0]
    shl eax, 10
    mov [edx], eax
    mov eax, [edi + 0xa4]
    shl eax, 10
    mov [edx + 4], eax
    mov eax, [edi + 0xa8]
    add eax, 16
    shl eax, 10
    mov [edx + 8], eax
sphere_hit:
    mov eax, 1
    jmp sphere_return
sphere_miss:
    xor eax, eax
sphere_return:
    pop edi
    pop esi
    pop ebx
    ret 12

; 614B80 applies a single tick of displacement. G remains native. Clear
; the vertical speed without stopping the clock, inputs or cancel flags.
; Only a living target still in hitstun can be kept in front. Stop on
; cancel or a new move. No new lifetime state or persistent actor pointer.
; Both counter pairs use the same timing. Keep the airborne attacker
; up through the counter animation. A whiff cannot suspend a bystander.
true_air:
    cmp dword ptr [edi + 0x158c], 0
    jne air_native
    pushad
    mov esi, [0x86cf88]
    test esi, esi
    jz air_done
    ; Normalize timed phases 4/5 to windup phases 1/2. Phase 3 is the
    ; unpowered auto-strike and must never hold the player or any target.
    mov edx, [esi + 0x15c4]
    cmp edx, 4
    jb air_phase
    sub edx, 3
air_phase:
    lea eax, [edx - 1]
    cmp eax, 1
    ja air_done
    cmp dword ptr [esi + 0x1480], 43
    jae air_done
    cmp dword ptr [esi + 0x15b8], 9
    jne air_sou
    cmp dword ptr [esi + 0x18dc], 153
    jne air_done
    jmp air_confirm
air_sou:
    cmp dword ptr [esi + 0x15b8], 120
    jne air_done
    cmp dword ptr [esi + 0x18dc], 211
    jne air_done
air_confirm:
    cmp dword ptr [esi + 0x161c], 0
    jle air_done
    cmp edi, esi
    jne air_target
    mov eax, [esi + 0xa8]
    cmp eax, [esi + 0x1768]
    jle air_done
    cmp edx, 1
    je air_hold
    cmp dword ptr [esi + 0x1480], 23
    jb air_hold
    mov eax, [esi + 0x154]
    test eax, eax
    jz air_done
    cmp dword ptr [eax + 0x110], 0
    jle air_done
    jmp air_hold
air_target:
    cmp edx, 2
    jne air_done
    cmp dword ptr [edi + 0x161c], 0
    jle air_done
    cmp dword ptr [edi + 0x18ec], 0
    jle air_done
    ; Test the current attack's victim history, not the current lock.
    push edi
    mov ecx, esi
    call 0x60d6c0
    test eax, eax
    jz air_done
    cmp dword ptr [eax + 12], 0
    jle air_done
    ; Update the native fixed-point position before 614B80 applies
    ; movement. This prevents crowd collision from ejecting one target
    ; before the player can cancel the shoulder into a straight punch.
    mov ebx, esi
    call strike_anchor
    shl edx, 10
    shl ecx, 10
    mov [ebp + 0x1c], edx
    mov [ebp + 0x20], ecx
    mov dword ptr [ebp + 0x28], 0
    mov dword ptr [ebp + 0x2c], 0
    mov eax, [esi + 0xa8]
    cmp eax, [esi + 0x1768]
    jle air_done
    cmp eax, [edi + 0x1768]
    jl air_done
    shl eax, 10
    mov [ebp + 0x24], eax
air_hold:
    mov eax, [ebp + 0x14]
    test eax, eax
    jz air_done
    mov dword ptr [ebp + 0x30], 0
    mov dword ptr [eax + 0x10], 0
air_done:
    popad
air_native:
    cmp dword ptr [edi + 0x15e8], 0
    jmp 0x614c93
