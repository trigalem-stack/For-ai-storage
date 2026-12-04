extends CharacterBody3D

enum State {
	PATROL,
	INVESTIGATE,
	CHASE,
	PAUSE_ACTION
}

const GRAVITY := 18.0
const WALK_SPEED := 2.85
const INVESTIGATE_SPEED := 3.7
const CHASE_SPEED := 5.35
const SIGHT_RANGE := 16.5
const GRAB_DISTANCE := 1.65

var state: State = State.PATROL
var world_ref: Node = null
var astar: AStar3D = AStar3D.new()
var patrol_ids: Array[int] = []
var path_points: PackedVector3Array = PackedVector3Array()
var path_idx: int = 0

var investigate_pos: Vector3 = Vector3.ZERO
var last_seen_pos: Vector3 = Vector3.ZERO
var chase_lose_timer: float = 0.0
var pause_timer: float = 0.0
var awareness: float = 0.0 # 0..1
var step_timer: float = 0.0
var door_check_timer: float = 0.0

var visual_root: Node3D = null
var anim_player: AnimationPlayer = null
var current_anim: String = ""
var alert_badge: Label3D = null
var freeze_ai: bool = false

func _ready() -> void:
	collision_layer = 4
	collision_mask = 1
	var col := CollisionShape3D.new()
	var cap := CapsuleShape3D.new()
	cap.radius = 0.42
	cap.height = 1.75
	col.shape = cap
	col.position = Vector3(0, 0.9, 0)
	add_child(col)

	_build_character_model()
	_build_alert_badge()

func _build_alert_badge() -> void:
	alert_badge = Label3D.new()
	alert_badge.text = ""
	alert_badge.font_size = 72
	alert_badge.outline_size = 12
	alert_badge.billboard = BaseMaterial3D.BILLBOARD_ENABLED
	alert_badge.position = Vector3(0, 2.35, 0)
	alert_badge.no_depth_test = true
	add_child(alert_badge)

func _build_character_model() -> void:
	var base := AssetLoader.load_glb_scene("res://assets/models/neighbor/Body.glb")
	if base == null:
		# Fallback stylized mesh if GLB missing
		var mi := MeshInstance3D.new()
		var cm := CapsuleMesh.new()
		cm.radius = 0.38
		cm.height = 1.7
		mi.mesh = cm
		mi.position = Vector3(0, 0.9, 0)
		add_child(mi)
		return
	visual_root = base
	visual_root.scale = Vector3(0.92, 0.92, 0.92)
	add_child(visual_root)

	var rig := visual_root.get_node_or_null("Rig_Medium")
	var skel: Skeleton3D = null
	if rig:
		skel = rig.get_node_or_null("Skeleton3D")

	# Attach clothing, hair & mustache onto Body Skeleton3D
	if skel != null:
		_attach_part(skel, "res://assets/models/neighbor/top_long.glb", Color(0.86, 0.56, 0.14)) # Iconic yellow-orange sweater
		_attach_part(skel, "res://assets/models/neighbor/bottom_trousers.glb", Color(0.22, 0.27, 0.38)) # Blue-grey trousers
		_attach_part(skel, "res://assets/models/neighbor/boots_tall.glb", Color(0.24, 0.15, 0.09)) # Brown work boots
		_attach_part(skel, "res://assets/models/neighbor/hair_balding.glb", Color(0.25, 0.14, 0.09)) # Balding brown hair
		_attach_part(skel, "res://assets/models/neighbor/beard_short.glb", Color(0.22, 0.12, 0.08)) # Thick mustache/beard

		# Attach hammer prop to right hand slot
		var ba := BoneAttachment3D.new()
		ba.bone_name = "handslot.r"
		skel.add_child(ba)
		var hammer := AssetLoader.load_glb_scene("res://assets/models/neighbor/hammer.glb")
		if hammer:
			hammer.scale = Vector3(0.85, 0.85, 0.85)
			hammer.rotation_degrees = Vector3(90, 0, 0)
			ba.add_child(hammer)

	# Build AnimationPlayer with MovementBasic + General animations
	anim_player = AnimationPlayer.new()
	visual_root.add_child(anim_player)
	anim_player.root_node = NodePath("..")

	var lib := AnimationLibrary.new()
	for anim_glb in [
		"res://assets/models/neighbor/Rig_Medium_MovementBasic.glb",
		"res://assets/models/neighbor/Rig_Medium_General.glb"
	]:
		var src := AssetLoader.load_glb_scene(anim_glb)
		if src == null:
			continue
		var src_ap := _find_anim_player(src)
		if src_ap:
			for aname in src_ap.get_animation_list():
				var anim := src_ap.get_animation(aname).duplicate() as Animation
				if aname in ["Idle_A", "Idle_B", "Walking_A", "Walking_B", "Running_A", "Running_B"]:
					anim.loop_mode = Animation.LOOP_LINEAR
				lib.add_animation(aname, anim)
		src.queue_free()

	anim_player.add_animation_library("", lib)
	_play_anim("Idle_A")

func _find_anim_player(n: Node) -> AnimationPlayer:
	if n is AnimationPlayer:
		return n
	for c in n.get_children():
		var res := _find_anim_player(c)
		if res:
			return res
	return null

func _attach_part(skel: Skeleton3D, path: String, tint: Color) -> void:
	var part := AssetLoader.load_glb_scene(path)
	if part == null:
		return
	var meshes: Array[MeshInstance3D] = []
	_collect_meshes(part, meshes)
	for mi in meshes:
		var new_mi := MeshInstance3D.new()
		new_mi.mesh = mi.mesh.duplicate() if mi.mesh else null
		new_mi.name = mi.name
		if new_mi.mesh:
			var mat := StandardMaterial3D.new()
			mat.albedo_color = tint
			mat.roughness = 0.78
			for s in range(new_mi.mesh.get_surface_count()):
				new_mi.set_surface_override_material(s, mat)
		skel.add_child(new_mi)
		new_mi.skeleton = NodePath("..")
	part.queue_free()

func _collect_meshes(n: Node, out: Array[MeshInstance3D]) -> void:
	if n is MeshInstance3D:
		out.append(n)
	for c in n.get_children():
		_collect_meshes(c, out)

func _play_anim(anim_name: String, blend: float = 0.18) -> void:
	if anim_player == null or current_anim == anim_name:
		return
	if anim_player.has_animation(anim_name):
		anim_player.play(anim_name, blend)
		current_anim = anim_name

func setup_waypoints(points: Array[Vector3], edges: Array, patrol_indices: Array[int]) -> void:
	astar.clear()
	for i in range(points.size()):
		astar.add_point(i, points[i])
	for e in edges:
		if e.size() >= 2:
			astar.connect_points(e[0], e[1], true)
	patrol_ids = patrol_indices.duplicate()
	if patrol_ids.size() > 0:
		_pick_next_patrol()

func reset_to_patrol(spawn_pos: Vector3) -> void:
	global_position = spawn_pos
	velocity = Vector3.ZERO
	state = State.PATROL
	awareness = 0.0
	chase_lose_timer = 0.0
	freeze_ai = false
	path_points.clear()
	AudioMgr.set_chase(false)
	_update_badge()
	_pick_next_patrol()

func _pick_next_patrol() -> void:
	if patrol_ids.is_empty():
		return
	var target_id: int = patrol_ids[randi() % patrol_ids.size()]
	var target_pos := astar.get_point_position(target_id)
	_build_path_to(target_pos)

func _build_path_to(target_pos: Vector3) -> void:
	if astar.get_point_count() == 0:
		path_points = PackedVector3Array([target_pos])
		path_idx = 0
		return
	var start_id := astar.get_closest_point(global_position)
	var end_id := astar.get_closest_point(target_pos)
	var pts := astar.get_point_path(start_id, end_id)
	var arr := PackedVector3Array()
	for p in pts:
		arr.append(p)
	arr.append(target_pos)
	path_points = arr
	path_idx = 0

func hear_noise(pos: Vector3, radius: float) -> void:
	if freeze_ai or state == State.CHASE:
		return
	if global_position.distance_to(pos) <= radius:
		investigate_pos = pos
		state = State.INVESTIGATE
		awareness = maxf(awareness, 0.55)
		_build_path_to(pos)
		_update_badge()

func _physics_process(delta: float) -> void:
	if freeze_ai:
		return

	if not is_on_floor():
		velocity.y -= GRAVITY * delta
	else:
		velocity.y = 0.0

	var player: Node3D = world_ref.player if world_ref else null
	var can_see := false
	var dist_to_player := 999.0
	if player:
		dist_to_player = global_position.distance_to(player.global_position)
		can_see = _check_line_of_sight(player)

	# State transitions
	if can_see:
		last_seen_pos = player.global_position
		chase_lose_timer = 4.2
		if state != State.CHASE:
			state = State.CHASE
			awareness = 1.0
			AudioMgr.set_chase(true)
			if world_ref:
				world_ref.show_toast("СОСЕД ЗАМЕТИЛ ТЕБЯ! БЕГИ!")
	elif state == State.CHASE:
		chase_lose_timer -= delta
		if chase_lose_timer <= 0.0:
			state = State.INVESTIGATE
			investigate_pos = last_seen_pos
			awareness = 0.5
			AudioMgr.set_chase(false)
			_build_path_to(investigate_pos)
	else:
		awareness = maxf(0.0, awareness - delta * 0.25)

	# Grab check
	if state == State.CHASE and player and not player.is_hiding:
		var horiz_dist := Vector2(global_position.x - player.global_position.x, global_position.z - player.global_position.z).length()
		var vert_dist := absf(global_position.y - player.global_position.y)
		if horiz_dist <= GRAB_DISTANCE and vert_dist < 1.8 and can_see:
			_trigger_catch()
			return

	# Movement along path or direct chase
	var move_speed := 0.0
	if state == State.PAUSE_ACTION:
		pause_timer -= delta
		velocity.x = move_toward(velocity.x, 0.0, delta * 12.0)
		velocity.z = move_toward(velocity.z, 0.0, delta * 12.0)
		_play_anim("Idle_B")
		if pause_timer <= 0.0:
			state = State.PATROL
			_pick_next_patrol()
	elif state == State.CHASE and can_see and player and absf(global_position.y - player.global_position.y) < 1.6:
		# Direct pursuit on same floor!
		move_speed = CHASE_SPEED
		_steer_toward(player.global_position, move_speed, delta)
		_play_anim("Running_A")
	else:
		if state == State.CHASE and player:
			# Refresh path toward last_seen_pos
			if path_points.is_empty() or path_idx >= path_points.size() or randf() < delta * 2.5:
				_build_path_to(last_seen_pos)
			move_speed = CHASE_SPEED
			_play_anim("Running_A")
		elif state == State.INVESTIGATE:
			move_speed = INVESTIGATE_SPEED
			_play_anim("Walking_A")
		else:
			move_speed = WALK_SPEED
			_play_anim("Walking_A")

		if path_idx < path_points.size():
			var wp := path_points[path_idx]
			var flat_dist := Vector2(wp.x - global_position.x, wp.z - global_position.z).length()
			if flat_dist < 0.75 and absf(wp.y - global_position.y) < 1.8:
				path_idx += 1
			else:
				_steer_toward(wp, move_speed, delta)
		else:
			if state == State.INVESTIGATE:
				# Reached noise source; check nearby distractions to turn off
				if world_ref:
					world_ref.neighbor_check_distractions(global_position)
				state = State.PAUSE_ACTION
				pause_timer = 2.4
			else:
				state = State.PAUSE_ACTION
				pause_timer = randf_range(1.2, 2.8)

	move_and_slide()

	# Footstep audio
	var horiz_speed := Vector2(velocity.x, velocity.z).length()
	if horiz_speed > 0.6 and is_on_floor():
		step_timer -= delta * (horiz_speed / 2.8)
		if step_timer <= 0.0:
			step_timer = 0.48
			if world_ref:
				AudioMgr.play_footstep(false, true, global_position, world_ref.get_player_pos())

	# Auto-open unlocked doors in front
	door_check_timer -= delta
	if door_check_timer <= 0.0:
		door_check_timer = 0.25
		_check_doors_ahead()

	_update_badge()

func _steer_toward(target: Vector3, speed: float, delta: float) -> void:
	var dir := target - global_position
	dir.y = 0.0
	if dir.length_squared() > 0.001:
		dir = dir.normalized()
		velocity.x = lerp(velocity.x, dir.x * speed, clampf(delta * 8.0, 0.0, 1.0))
		velocity.z = lerp(velocity.z, dir.z * speed, clampf(delta * 8.0, 0.0, 1.0))
		# Visual root faces +Z in KayKit Rig_Medium
		var target_yaw := atan2(dir.x, dir.z)
		if visual_root:
			visual_root.rotation.y = lerp_angle(visual_root.rotation.y, target_yaw, clampf(delta * 10.0, 0.0, 1.0))

func _check_line_of_sight(player: Node3D) -> bool:
	if player.is_hiding:
		return false
	var eye := global_position + Vector3(0, 1.55, 0)
	var target := player.global_position + Vector3(0, 1.15, 0)
	var to_p := target - eye
	var dist := to_p.length()
	var max_r := SIGHT_RANGE if not player.is_crouching else SIGHT_RANGE * 0.72
	if dist > max_r:
		return false
	# Facing direction of visual_root (+Z rotated by visual_root.rotation.y)
	var fwd := Vector3(0, 0, 1)
	if visual_root:
		fwd = Vector3(sin(visual_root.rotation.y), 0, cos(visual_root.rotation.y))
	var dot := fwd.dot(Vector3(to_p.x, 0, to_p.z).normalized())
	# Close proximity senses player even slightly wider
	var min_dot := -0.2 if dist < 3.2 else 0.25
	if dot < min_dot:
		return false
	var space := get_world_3d().direct_space_state
	var q := PhysicsRayQueryParameters3D.create(eye, target)
	q.collision_mask = 1 # World walls & closed doors
	q.exclude = [get_rid(), player.get_rid()]
	var hit := space.intersect_ray(q)
	return hit.is_empty()

func _check_doors_ahead() -> void:
	if world_ref == null:
		return
	for d in world_ref.doors:
		if is_instance_valid(d) and d.global_position.distance_to(global_position) < 2.2:
			d.neighbor_open_door()

func _trigger_catch() -> void:
	freeze_ai = true
	velocity = Vector3.ZERO
	_play_anim("Hit_A", 0.05)
	AudioMgr.play_caught()
	if world_ref:
		world_ref.on_player_caught()

func _update_badge() -> void:
	if alert_badge == null:
		return
	if state == State.CHASE:
		alert_badge.text = "!"
		alert_badge.modulate = Color(1.0, 0.18, 0.15)
	elif state == State.INVESTIGATE:
		alert_badge.text = "?"
		alert_badge.modulate = Color(1.0, 0.85, 0.2)
	else:
		alert_badge.text = ""
