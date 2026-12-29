; NeXAS DiveX 1.08 - character picker only. The first 64 bytes are a read-only
; jump directory. The packer supplies the current number of playable actors.
; ESI = item, +0x9c = native command (697 + logical index). Each item owns its
; original sprite, actor, lock and portrait. Only its position and input group
; change on a turn. Inactive buttons live outside the canvas and UI mask.
.long 0
.long geometry
.long menu_ready
.long focus
.long direction
.long classify
.long poll
.long grid_plate
.long page
.long horizontal,0,0,0,0,0,0

; Set the original column and row within a 10 x 7 page.
geometry:
    lea eax, [edi - 697]
    xor edx, edx
    mov ecx, 70
    div ecx
    mov eax, edx
    xor edx, edx
    mov ecx, 10
    div ecx
    imul edx, edx, 50
    add edx, 310
    imul eax, eax, 53
    add eax, 65
    mov [esi + 0xa0], edx
    mov [esi + 0xa4], eax
    jmp 0x552e06

; EAX = absolute index, choose the containing page. The item registry uses
; 12 bytes per entry, starting at [0xbf228c]. Do not reuse the command as an ID.
page:
    pushad
    xor edx, edx
    mov ecx, 70
    div ecx
    imul ebp, eax, 70
    mov edi, [0xbf228c]
    lea edi, [edi + 8364]
    xor ebx, ebx
place:
    mov esi, [edi]
    test esi, esi
    jz following
    cmp dword ptr [esi], 0x7e8194
    jne following
    mov eax, [esi + 0x154]
    mov edx, ebx
    sub edx, ebp
    cmp edx, 70
    jae parked
    mov dword ptr [esi + 0x148], 58
    mov dword ptr [esi + 0x14c], 64
    mov dword ptr [esi + 0x150], 0x160005
    jmp position
parked:
    mov dword ptr [esi + 0x148], -1
    mov dword ptr [esi + 0x14c], 0
    add eax, 1600
position:
    mov [esi + 0xa0], eax
following:
    add edi, 12
    inc ebx
    cmp ebx, dword ptr [0xce1000]
    jb place
    popad
    ret

; The constructor has recorded the current actor's physical command on the stack.
menu_ready:
    push eax
    mov eax, [esp + 0x1c]
    sub eax, 697
    cmp eax, dword ptr [0xce1000]
    jb ready
    xor eax, eax
ready:
    call page
    pop eax
    mov ecx, [esp + 0x64]
    pop edi
    mov eax, esi
    jmp 0x54ff1d

; Native focus (also used for mouse and reentry). Change the display before
; the game's own highlight and detail callbacks. Other screens stay native.
focus:
    pushfd
    pushad
    cmp dword ptr [0xbe8634], 0
    je focus_done
    mov eax, [esp + 40]
    sub eax, 697
    cmp eax, dword ptr [0xce1000]
    jae focus_done
    mov edx, [0xbf228c]
    lea ecx, [eax + eax*2]
    mov ecx, [edx + ecx*4 + 8364]
    test ecx, ecx
    jz focus_done
    cmp dword ptr [ecx], 0x7e8194
    jne focus_done
    cmp dword ptr [ecx + 0xa0], 800
    jl focus_done
    call page
focus_done:
    popad
    popfd
    push ebp
    mov ebp, esp
    and esp, -8
    jmp 0x798546

; Direction input already resolved by the keyboard / gamepad mapper.
; Up/down wrap within a column and skip the unoccupied tail of a partial row.
; Left/right wrap within the current row. No simulated click is generated.
direction:
    pushad
    mov edi, [esp + 36]
    call move
    popad
    jnc native_vertical
    ret 4
native_vertical:
    jmp 0x798f40
horizontal:
    pushad
    mov ebx, [esp + 36]
    mov edi, [esp + 40]
    call move
    popad
    jnc native_horizontal
    ret 36
native_horizontal:
    jmp 0x798c40
move:
    cmp dword ptr [0xbe8634], 0
    je original
    mov esi, [ebx + 0x24]
    test esi, esi
    jz original
    cmp dword ptr [esi], 0x7e8194
    jne original
    cmp edi, 3
    ja original
    mov eax, [esi + 0x9c]
    sub eax, 697
    mov ecx, [0xce1000]
    cmp eax, ecx
    jae original
    test edi, edi
    jz up
    cmp edi, 1
    je down
    mov esi, eax
    xor edx, edx
    mov ebp, 10
    div ebp
    mov eax, esi
    sub esi, edx
    cmp edi, 2
    je left
    inc eax
    cmp edx, 9
    je row_first
    cmp eax, ecx
    jb navigate
row_first:
    mov eax, esi
    jmp navigate
left:
    dec eax
    test edx, edx
    jnz navigate
    lea eax, [esi + 9]
    cmp eax, ecx
    jb navigate
    lea eax, [ecx - 1]
    jmp navigate
up:
    sub eax, 10
    jns navigate
up_wrap:
    add eax, 10
    cmp eax, ecx
    jb up_wrap
    sub eax, 10
    jmp navigate
down:
    add eax, 10
    cmp eax, ecx
    jb navigate
    xor edx, edx
    mov ebp, 10
    div ebp
    mov eax, edx
navigate:
    add eax, 697
    push 0
    push eax
    mov ecx, ebx
    call 0x798540
    stc
    ret
original:
    clc
    ret

; Commands 767..790 have different meanings in other menus. Dispatch by
; selector type as well as range. EAX here is command minus 657.
classify:
    cmp dword ptr [0xbe8634], 0
    je other
    push ecx
    push edx
    lea edx, [eax - 40]
    cmp edx, dword ptr [0xce1000]
    jae fallback
    lea edx, [edx+edx*2]
    mov ecx, [0xbf228c]
    mov ecx, [ecx+edx*4+8364]
    test ecx, ecx
    jz fallback
    cmp dword ptr [ecx], 0x7e8194
    jne fallback
    mov eax, 11
    pop edx
    pop ecx
    ret
fallback:
    pop edx
    pop ecx
other:
    movzx eax, byte ptr [eax + 0x7aa9f4]
    ret

; Direct page changes are scoped to this menu. DirectInput stores one edge
; per key in the second buffer. Consume only the action we handle here.
; The engine has already converted client pixels into 800 x 600 coordinates.
poll:
    call 0x728290
    pushfd
    pushad
    cmp dword ptr [0x879a10], 64
    jne poll_done
    cmp dword ptr [0xbe8634], 0
    je poll_done
    cmp dword ptr [0xbf240c], 0
    jne poll_done
    mov ebx, [0x879a0c]
    test ebx, ebx
    jz poll_done
    mov edx, [0xbf228c]
    test edx, edx
    jz poll_done
    mov esi, [edx + 8364]
    test esi, esi
    jz poll_done
    cmp dword ptr [esi], 0x7e8194
    jne poll_done
    xor edi, edi
    test byte ptr [0x876f7f], 1
    jz page_keys
    mov eax, [0x876f88]
    sub eax, 450
    cmp eax, 24
    jae poll_done
    mov eax, [0x876f8c]
    sub eax, 53
    cmp eax, 164
    jae poll_done
    mov byte ptr [0x876f7f], 0
    cmp eax, 82
    jb same_page
    mov edi, 70
    jmp same_page
page_keys:
    cmp byte ptr [0x877159], 0
    jne change_page
    cmp byte ptr [0x877161], 0
    jne change_page
    cmp dword ptr [0x876f84], 0
    je poll_done
change_page:
    mov byte ptr [0x877159], 0
    mov byte ptr [0x877161], 0
    mov dword ptr [0x876f84], 0
    cmp dword ptr [esi + 0x14c], 0
    je turn
    mov edi, 70
    jmp turn
same_page:
    xor eax, eax
    cmp dword ptr [esi + 0x14c], 0
    jne on_first
    mov eax, 70
on_first:
    cmp eax, edi
    je poll_done
turn:
    mov esi, [ebx + 0x24]
    test esi, esi
    jz target
    cmp dword ptr [esi], 0x7e8194
    jne target
    mov eax, [esi + 0x9c]
    sub eax, 697
    xor edx, edx
    mov ecx, 10
    div ecx
    add edx, edi
    cmp edx, [0xce1000]
    jae target
    mov edi, edx
target:
    add edi, 697
    push 0
    push edi
    mov ecx, ebx
    call 0x798540
poll_done:
    popad
    popfd
    ret

; The first baseplate on each page also owns the two page tabs in the
; space above the pilot name. Its child follows the off-screen page.
grid_plate:
    cmp dword ptr [esi + 0x9c], 697
    je plate_one
    cmp dword ptr [esi + 0x9c], 767
    je plate_two
    push 6
    jmp plate
plate_one:
    push 12
    jmp plate
plate_two:
    push 13
plate:
    lea ecx, [esi + 0x44]
    jmp 0x5528df
