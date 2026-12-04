extends CharacterBody3D
const Interactable = preload("res://scripts/interactable.gd")

const WALK_SPEED := 4.4
const SPRINT_SPEED := 6.3
const CROUCH_SPEED := 2.4
const JUMP_VELOCITY := 6.3
const GRAVITY := 16.5
const STAND_HEIGHT := 1.65
const CROUCH_HEIGHT := 1.05
const STAND_CAM_Y := 1.48
const CROUCH_CAM_Y := 0.88
const INTERACT_RANGE := 3.5

var world_ref: Node = null
var hud_ref: Node = null

var head: Node3D
var cam: Camera3D
var hand_anchor: Node3D
var col_shape: CollisionShape3D
var cap_shape: CapsuleShape3D

var yaw: float = 0.0
var pitch: float = 0.0
var touch_sensitivity: float = 0.0042

var touch_move_vec: Vector2 = Vector2.ZERO
var touch_sprint: bool = false
var is_crouching: bool = false
var is_hiding: bool = false
var current_closet: Interactable = null
var pre_hide_pos: Vector3 = Vector3.ZERO
var frozen: bool = false

# 4-slot inventory: Array of Dictionaries {id, name}
var inventory: Array = [null, null, null, null]
var selected_slot: int = 0
var held_visual: Node3D = null

var step_timer: float = 0.0
var current_target: Interactable = null
var bob_time: float = 0.0

func _ready() -> void:
	collision_layer = 2
	collision_mask = 1

	cap_shape = CapsuleShape3D.new()
	cap_shape.radius = 0.34
	cap_shape.height = STAND_HEIGHT
	col_shape = CollisionShape3D.new()
	col_shape.shape = cap_shape
	col_shape.position = Vector3(0, STAND_HEIGHT * 0.5, 0)
	add_child(col_shape)

	head = Node3D.new()
	head.position = Vector3(0, STAND_CAM_Y, 0)
	add_child(head)

	cam = Camera3D.new()
	cam.fov = 74.0
	cam.near = 0.08
	cam.far = 140.0
	cam.current = true
	head.add_child(cam)

	hand_anchor = Node3D.new()
	hand_anchor.position = Vector3(0.32, -0.26, -0.52)
	cam.add_child(hand_anchor)

	floor_max_angle = deg_to_rad(52.0)
	floor_snap_length = 0.25

func reset_player(pos: Vector3, look_yaw: float = 0.0) -> void:
	is_hiding = false
	current_closet = null
	is_crouching = false
	frozen = false
	velocity = Vector3.ZERO
	global_position = pos
	yaw = look_yaw
	pitch = 0.0
	rotation.y = yaw
	head.rotation.x = pitch
	cap_shape.height = STAND_HEIGHT
	col_shape.position.y = STAND_HEIGHT * 0.5
	head.position.y = STAND_CAM_Y

func apply_look_delta(dx: float, dy: float) -> void:
	if frozen:
		return
	yaw -= dx * touch_sensitivity
	pitch = clampf(pitch - dy * touch_sensitivity, -1.35, 1.35)
	rotation.y = yaw
	head.rotation.x = pitch

func _unhandled_input(event: InputEvent) -> void:
	if frozen:
		return
	if event is InputEventMouseMotion and Input.get_mouse_mode() == Input.MOUSE_MODE_CAPTURED:
		apply_look_delta(event.relative.x, event.relative.y)
	elif event is InputEventKey and event.pressed and not event.echo:
		if event.keycode == KEY_E:
			trigger_interact()
		elif event.keycode == KEY_Q or event.keycode == KEY_G:
			trigger_throw(true)
		elif event.keycode == KEY_F:
			trigger_throw(false)
		elif event.keycode == KEY_C:
			toggle_crouch()
		elif event.keycode == KEY_1:
			select_slot(0)
		elif event.keycode == KEY_2:
			select_slot(1)
		elif event.keycode == KEY_3:
			select_slot(2)
		elif event.keycode == KEY_4:
			select_slot(3)

func _physics_process(delta: float) -> void:
	if frozen:
		return

	if is_hiding:
		_scan_interactable()
		return

	# Smooth crouch transition
	var target_h := CROUCH_HEIGHT if is_crouching else STAND_HEIGHT
	var target_cam := CROUCH_CAM_Y if is_crouching else STAND_CAM_Y
	cap_shape.height = move_toward(cap_shape.height, target_h, delta * 5.0)
	col_shape.position.y = cap_shape.height * 0.5
	head.position.y = move_toward(head.position.y, target_cam, delta * 5.0)

	# Gravity & Jump
	if not is_on_floor():
		velocity.y -= GRAVITY * delta
	else:
		if Input.is_key_pressed(KEY_SPACE):
			velocity.y = JUMP_VELOCITY

	# Combine touch joystick + keyboard WASD
	var move_input := touch_move_vec
	var kb := Vector2.ZERO
	if Input.is_key_pressed(KEY_W): kb.y -= 1.0
	if Input.is_key_pressed(KEY_S): kb.y += 1.0
	if Input.is_key_pressed(KEY_A): kb.x -= 1.0
	if Input.is_key_pressed(KEY_D): kb.x += 1.0
	if kb.length_squared() > 0.01:
		move_input = kb.normalized()

	var sprinting := touch_sprint or Input.is_key_pressed(KEY_SHIFT)
	var speed := CROUCH_SPEED if is_crouching else (SPRINT_SPEED if sprinting else WALK_SPEED)

	var basis_yaw := Basis(Vector3.UP, yaw)
	var dir := (basis_yaw * Vector3(move_input.x, 0.0, move_input.y))
	dir.y = 0.0
	if dir.length() > 1.0:
		dir = dir.normalized()

	var accel := 12.0 if is_on_floor() else 5.5
	velocity.x = lerp(velocity.x, dir.x * speed, clampf(delta * accel, 0.0, 1.0))
	velocity.z = lerp(velocity.z, dir.z * speed, clampf(delta * accel, 0.0, 1.0))

	move_and_slide()

	# Footsteps + subtle camera bob
	var hvel := Vector2(velocity.x, velocity.z).length()
	if hvel > 0.5 and is_on_floor():
		bob_time += delta * hvel * 2.1
		cam.position.y = sin(bob_time) * 0.035
		step_timer -= delta * (hvel / 3.8)
		if step_timer <= 0.0:
			step_timer = 0.44
			AudioMgr.play_footstep(is_crouching, false)
	else:
		cam.position.y = lerp(cam.position.y, 0.0, delta * 8.0)

	_scan_interactable()

func trigger_jump() -> void:
	if frozen or is_hiding:
		return
	if is_on_floor():
		velocity.y = JUMP_VELOCITY

func toggle_crouch() -> void:
	if frozen or is_hiding:
		return
	is_crouching = not is_crouching

func _scan_interactable() -> void:
	var space := get_world_3d().direct_space_state
	var origin := cam.global_position
	var fwd := -cam.global_transform.basis.z
	var q := PhysicsRayQueryParameters3D.create(origin, origin + fwd * INTERACT_RANGE)
	q.collision_mask = 1 | 8 # World + Interactables
	q.exclude = [get_rid()]
	var hit := space.intersect_ray(q)
	var found: Interactable = null
	if not hit.is_empty():
		var col_node: Node = hit["collider"] as Node
		found = _find_interactable_ancestor(col_node)
	current_target = found
	if hud_ref and hud_ref.has_method("set_interact_prompt"):
		var txt := ""
		if current_target != null:
			txt = current_target.get_prompt(self)
		elif is_hiding and current_closet != null:
			txt = current_closet.get_prompt(self)
		hud_ref.set_interact_prompt(txt)

func _find_interactable_ancestor(n: Node) -> Interactable:
	var cur := n
	while cur != null:
		if cur is Interactable:
			return cur
		cur = cur.get_parent()
	return null

func trigger_interact() -> void:
	if frozen:
		return
	if is_hiding and current_closet != null:
		current_closet.interact(self)
		return
	if current_target != null:
		current_target.interact(self)

func toggle_hide_in_closet(closet: Interactable) -> void:
	if not is_hiding:
		is_hiding = true
		current_closet = closet
		pre_hide_pos = global_position
		global_position = closet.hide_spot_pos
		velocity = Vector3.ZERO
		is_crouching = false
		if world_ref:
			world_ref.show_toast("Ты спрятался в шкафу! Нажми «Действие», чтобы выйти.")
	else:
		is_hiding = false
		global_position = closet.exit_spot_pos
		current_closet = null

func pickup_item(item_id: String, item_name: String, source_node: Node3D) -> bool:
	var slot_idx := -1
	if inventory[selected_slot] == null:
		slot_idx = selected_slot
	else:
		for i in range(inventory.size()):
			if inventory[i] == null:
				slot_idx = i
				break
	if slot_idx == -1:
		if world_ref:
			world_ref.show_toast("Инвентарь полон! Выбрось предмет (кнопка «Бросить»).")
		return false
	inventory[slot_idx] = {"id": item_id, "name": item_name}
	selected_slot = slot_idx
	if is_instance_valid(source_node):
		source_node.queue_free()
	_refresh_hand_visual()
	if hud_ref and hud_ref.has_method("update_inventory"):
		hud_ref.update_inventory(inventory, selected_slot)
	if world_ref:
		world_ref.show_toast("Подобрано: " + item_name)
	return true

func select_slot(idx: int) -> void:
	if idx < 0 or idx >= inventory.size():
		return
	selected_slot = idx
	_refresh_hand_visual()
	if hud_ref and hud_ref.has_method("update_inventory"):
		hud_ref.update_inventory(inventory, selected_slot)

func get_held_item_id() -> String:
	var entry = inventory[selected_slot]
	if entry == null:
		return ""
	return entry["id"]

func has_item(item_id: String) -> bool:
	for entry in inventory:
		if entry != null and entry["id"] == item_id:
			return true
	return false

func trigger_throw(hard_throw: bool = true) -> void:
	if frozen or is_hiding:
		return
	var entry = inventory[selected_slot]
	if entry == null:
		return
	var id: String = entry["id"]
	var dname: String = entry["name"]
	inventory[selected_slot] = null
	_refresh_hand_visual()
	if hud_ref and hud_ref.has_method("update_inventory"):
		hud_ref.update_inventory(inventory, selected_slot)

	var spawn_pos := cam.global_position + (-cam.global_transform.basis.z * 0.9)
	if not hard_throw and id == "cardboard_box":
		# Place box neatly in front to stack & climb!
		var place_pos := global_position + (-Basis(Vector3.UP, yaw).z * 1.15)
		place_pos.y = global_position.y + 0.45
		if world_ref:
			world_ref.spawn_world_prop(id, dname, place_pos, Vector3.ZERO, false)
		AudioMgr.play_sfx("drop_leather.ogg", -6.0)
	else:
		var vel := -cam.global_transform.basis.z * (13.5 if hard_throw else 4.5) + Vector3(0, 2.4, 0)
		if world_ref:
			world_ref.spawn_world_prop(id, dname, spawn_pos, vel, true)
		AudioMgr.play_sfx("chop.ogg", -6.0, 1.2)

func _refresh_hand_visual() -> void:
	if is_instance_valid(held_visual):
		held_visual.queue_free()
		held_visual = null
	var entry = inventory[selected_slot]
	if entry == null:
		return
	if world_ref and world_ref.has_method("create_item_mesh"):
		held_visual = world_ref.create_item_mesh(entry["id"])
		if held_visual:
			held_visual.scale = Vector3(0.45, 0.45, 0.45)
			hand_anchor.add_child(held_visual)
