extends Node3D
const Interactable = preload("res://scripts/interactable.gd")
const NeighborAI = preload("res://scripts/neighbor_ai.gd")

var player: CharacterBody3D = null
var neighbor: CharacterBody3D = null
var hud: Node = null
var main_ref: Node = null

var doors: Array[Interactable] = []
var distractions: Array[Interactable] = []
var basement_power_disabled: bool = false

var _mat_cache: Dictionary = {}
var _active_thrown: Array[Dictionary] = []

func get_player_pos() -> Vector3:
	return player.global_position if player else Vector3.ZERO

func show_toast(msg: String) -> void:
	if hud and hud.has_method("show_toast"):
		hud.show_toast(msg)

func disable_basement_power() -> void:
	basement_power_disabled = true
	if hud and hud.has_method("update_objectives"):
		hud.update_objectives(self)

func alert_neighbor_noise(pos: Vector3, radius: float) -> void:
	if neighbor:
		neighbor.hear_noise(pos, radius)

func neighbor_check_distractions(pos: Vector3) -> void:
	for d in distractions:
		if is_instance_valid(d) and d.is_active and d.global_position.distance_to(pos) < 3.5:
			d.is_active = false
			if d.screen_mat:
				d.screen_mat.emission_enabled = false
			AudioMgr.play_sfx_3d("metal_click.ogg", d.global_position, get_player_pos(), 16.0)

func on_player_caught() -> void:
	if main_ref and main_ref.has_method("handle_caught"):
		main_ref.handle_caught()

func trigger_victory() -> void:
	if main_ref and main_ref.has_method("handle_victory"):
		main_ref.handle_victory()

func _mat(key: String, color: Color, rough: float = 0.85, metal: float = 0.0, alpha: float = 1.0, emit: Color = Color.BLACK) -> StandardMaterial3D:
	if _mat_cache.has(key):
		return _mat_cache[key]
	var m := StandardMaterial3D.new()
	m.albedo_color = color
	m.roughness = rough
	m.metallic = metal
	if alpha < 0.99:
		m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
		m.albedo_color.a = alpha
	if emit != Color.BLACK:
		m.emission_enabled = true
		m.emission = emit
		m.emission_energy_multiplier = 1.6
	_mat_cache[key] = m
	return m

func build_world(p_player: CharacterBody3D, p_hud: Node, p_main: Node) -> void:
	player = p_player
	hud = p_hud
	main_ref = p_main
	player.world_ref = self
	player.hud_ref = hud

	_setup_environment()
	_build_terrain_and_street()
	_build_player_porch()
	_build_neighbor_house()
	_build_basement()
	_build_yard_props_and_car()
	_build_furniture_and_puzzles()
	_build_neighbor()

func _setup_environment() -> void:
	var we := WorldEnvironment.new()
	var env := Environment.new()
	var sky := Sky.new()
	var sky_mat := ProceduralSkyMaterial.new()
	sky_mat.sky_top_color = Color(0.28, 0.52, 0.86)
	sky_mat.sky_horizon_color = Color(0.95, 0.72, 0.52)
	sky_mat.ground_bottom_color = Color(0.18, 0.24, 0.16)
	sky_mat.ground_horizon_color = Color(0.52, 0.58, 0.44)
	sky.sky_material = sky_mat
	env.sky = sky
	env.background_mode = Environment.BG_SKY
	env.ambient_light_source = Environment.AMBIENT_SOURCE_SKY
	env.ambient_light_energy = 0.68
	env.fog_enabled = true
	env.fog_light_color = Color(0.86, 0.74, 0.64)
	env.fog_density = 0.0045
	we.environment = env
	add_child(we)

	var sun := DirectionalLight3D.new()
	sun.rotation_degrees = Vector3(-42, 32, 0)
	sun.light_color = Color(1.0, 0.92, 0.78)
	sun.light_energy = 1.35
	sun.shadow_enabled = true
	sun.directional_shadow_mode = DirectionalLight3D.SHADOW_ORTHOGONAL
	sun.directional_shadow_max_distance = 45.0
	add_child(sun)

func _add_box(parent: Node3D, pos: Vector3, size: Vector3, mat: StandardMaterial3D, solid: bool = true, layer: int = 1) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	var bm := BoxMesh.new()
	bm.size = size
	mi.mesh = bm
	mi.material_override = mat
	mi.position = pos
	parent.add_child(mi)
	if solid:
		var sb := StaticBody3D.new()
		sb.collision_layer = layer
		sb.collision_mask = 0
		var cs := CollisionShape3D.new()
		var bs := BoxShape3D.new()
		bs.size = size
		cs.shape = bs
		sb.add_child(cs)
		mi.add_child(sb)
	return mi

func _add_ramp(pos: Vector3, size: Vector3, rot_deg: Vector3, mat: StandardMaterial3D) -> void:
	var mi := MeshInstance3D.new()
	var bm := BoxMesh.new()
	bm.size = size
	mi.mesh = bm
	mi.material_override = mat
	mi.position = pos
	mi.rotation_degrees = rot_deg
	add_child(mi)
	var sb := StaticBody3D.new()
	sb.collision_layer = 1
	var cs := CollisionShape3D.new()
	var bs := BoxShape3D.new()
	bs.size = size
	cs.shape = bs
	sb.add_child(cs)
	mi.add_child(sb)

func _build_terrain_and_street() -> void:
	var m_grass := _mat("grass", Color(0.32, 0.56, 0.26), 0.95)
	var m_road := _mat("road", Color(0.22, 0.23, 0.26), 0.92)
	var m_sidewalk := _mat("sidewalk", Color(0.68, 0.67, 0.63), 0.9)
	var m_stripe := _mat("stripe", Color(0.95, 0.85, 0.35), 0.7)
	var m_fence := _mat("fence", Color(0.94, 0.93, 0.89), 0.8)

	# Grass grounds around house (leaving basement pit open at X=1.2..7.8, Z=-8..-1.8)
	_add_box(self, Vector3(0, -0.5, 22), Vector3(80, 1.0, 24), m_grass)
	_add_box(self, Vector3(-16, -0.5, -4), Vector3(32, 1.0, 32), m_grass)
	_add_box(self, Vector3(24, -0.5, -4), Vector3(32, 1.0, 32), m_grass)
	_add_box(self, Vector3(4, -0.5, -24), Vector3(60, 1.0, 20), m_grass)
	# Floor patch under living room & kitchen (left half of house)
	_add_box(self, Vector3(-3.5, -0.5, -2.0), Vector3(9.0, 1.0, 12.5), m_grass)
	# Floor patch under hallway front (X=1..8, Z=-1.9..4.5)
	_add_box(self, Vector3(4.5, -0.5, 1.2), Vector3(7.2, 1.0, 6.4), m_grass)
	# Grass walkway behind house (Z=-14..-8)
	_add_box(self, Vector3(-10, -0.5, -11.5), Vector3(16, 1.0, 7.0), m_grass)
	_add_box(self, Vector3(12, -0.5, -11.5), Vector3(12, 1.0, 7.0), m_grass)

	# Asphalt Street (Z = 14.5 .. 20.5)
	_add_box(self, Vector3(0, 0.02, 17.5), Vector3(70, 0.05, 6.0), m_road)
	_add_box(self, Vector3(0, 0.05, 14.1), Vector3(70, 0.1, 1.1), m_sidewalk)
	_add_box(self, Vector3(0, 0.05, 20.9), Vector3(70, 0.1, 1.1), m_sidewalk)
	for sx in range(-28, 30, 5):
		_add_box(self, Vector3(sx, 0.06, 17.5), Vector3(2.4, 0.02, 0.2), m_stripe, false)

	# Driveway path to Neighbor's car
	_add_box(self, Vector3(-7.0, 0.03, 9.5), Vector3(3.8, 0.06, 9.0), m_sidewalk)
	# Front walkway to porch
	_add_box(self, Vector3(0, 0.03, 10.0), Vector3(2.4, 0.06, 7.5), m_sidewalk)

	# White picket fences along street (with driveway & front openings)
	_add_box(self, Vector3(-11.5, 0.55, 13.3), Vector3(4.5, 1.1, 0.18), m_fence)
	_add_box(self, Vector3(-3.2, 0.55, 13.3), Vector3(3.6, 1.1, 0.18), m_fence)
	_add_box(self, Vector3(7.5, 0.55, 13.3), Vector3(11.0, 1.1, 0.18), m_fence)
	_add_box(self, Vector3(-13.5, 0.55, 1.0), Vector3(0.18, 1.1, 24.5), m_fence)
	_add_box(self, Vector3(13.0, 0.55, 1.0), Vector3(0.18, 1.1, 24.5), m_fence)
	_add_box(self, Vector3(0, 0.55, -11.3), Vector3(26.5, 1.1, 0.18), m_fence)

func _build_player_porch() -> void:
	var m_wood := _mat("p_wood", Color(0.62, 0.45, 0.28))
	var m_wall := _mat("p_wall", Color(0.82, 0.85, 0.88))
	var m_roof := _mat("p_roof", Color(0.42, 0.26, 0.22))
	_add_box(self, Vector3(0, 0.15, 25.0), Vector3(6.5, 0.3, 4.5), m_wood)
	_add_box(self, Vector3(0, 1.8, 28.2), Vector3(6.5, 3.4, 2.2), m_wall)
	_add_box(self, Vector3(0, 3.6, 26.2), Vector3(7.2, 0.35, 6.6), m_roof)
	_add_box(self, Vector3(-2.8, 1.9, 23.2), Vector3(0.22, 3.2, 0.22), m_wood)
	_add_box(self, Vector3(2.8, 1.9, 23.2), Vector3(0.22, 3.2, 0.22), m_wood)

	var porch_light := OmniLight3D.new()
	porch_light.position = Vector3(0, 3.1, 24.0)
	porch_light.light_color = Color(1.0, 0.85, 0.55)
	porch_light.omni_range = 8.0
	add_child(porch_light)

	# Starter box right on player porch!
	spawn_world_prop("cardboard_box", "Коробка", Vector3(1.8, 0.65, 23.8), Vector3.ZERO, false)

func _build_neighbor_house() -> void:
	var m_ext_teal := _mat("ext_teal", Color(0.30, 0.58, 0.62), 0.85)
	var m_ext_peach := _mat("ext_peach", Color(0.88, 0.62, 0.42), 0.85)
	var m_int_wall := _mat("int_wall", Color(0.92, 0.88, 0.78), 0.88)
	var m_floor := _mat("wood_floor", Color(0.56, 0.38, 0.22), 0.78)
	var m_roof := _mat("roof_red", Color(0.68, 0.24, 0.20), 0.8)
	var m_trim := _mat("trim", Color(0.95, 0.94, 0.90), 0.75)

	# Ground Floor Wood Floors (leaving basement stairwell gap X=1.2..5.0, Z=-7.8..-2.1)
	_add_box(self, Vector3(-3.5, 0.04, -2.0), Vector3(9.0, 0.08, 12.0), m_floor)
	_add_box(self, Vector3(4.5, 0.04, 1.0), Vector3(7.0, 0.08, 6.0), m_floor)
	_add_box(self, Vector3(6.5, 0.04, -5.0), Vector3(3.0, 0.08, 6.0), m_floor)

	# Front Porch (Z = 4.0 .. 6.2, X = -2.4 .. 2.4)
	_add_box(self, Vector3(0, 0.15, 5.1), Vector3(4.8, 0.3, 2.2), m_floor)
	_add_box(self, Vector3(-2.1, 1.8, 6.0), Vector3(0.22, 3.2, 0.22), m_trim)
	_add_box(self, Vector3(2.1, 1.8, 6.0), Vector3(0.22, 3.2, 0.22), m_trim)
	_add_box(self, Vector3(0, 3.5, 5.2), Vector3(5.2, 0.28, 2.6), m_roof)

	# === GROUND FLOOR OUTER WALLS (Y = 0 .. 3.4) ===
	# Front Wall (Z = 4.0, X = -8 .. 8):
	#   Breakable Window at X = -4.5 (width 1.8m), Front Door at X = 0.0 (width 1.4m)
	_add_box(self, Vector3(-6.7, 1.7, 4.0), Vector3(2.6, 3.4, 0.25), m_ext_teal)
	_add_box(self, Vector3(-4.5, 0.5, 4.0), Vector3(1.8, 1.0, 0.25), m_ext_teal)
	_add_box(self, Vector3(-4.5, 3.0, 4.0), Vector3(1.8, 0.8, 0.25), m_ext_teal)
	_build_breakable_window(Vector3(-4.5, 1.8, 4.0), Vector3(1.8, 1.6, 0.08), 0.0)
	_add_box(self, Vector3(-2.15, 1.7, 4.0), Vector3(2.9, 3.4, 0.25), m_ext_teal)
	_add_box(self, Vector3(0.0, 2.9, 4.0), Vector3(1.4, 1.0, 0.25), m_ext_teal)
	_build_door(Vector3(0.0, 0.0, 4.0), 0.0, "Входная дверь", "", false, 0)
	_add_box(self, Vector3(4.35, 1.7, 4.0), Vector3(7.3, 3.4, 0.25), m_ext_teal)

	# West Wall (X = -8.0, Z = -8 .. 4)
	_add_box(self, Vector3(-8.0, 1.7, -2.0), Vector3(0.25, 3.4, 12.2), m_ext_teal)

	# East Wall (X = 8.0, Z = -8 .. 4) with Breakable Side Window at Z = 1.2
	_add_box(self, Vector3(8.0, 1.7, -3.85), Vector3(0.25, 3.4, 8.3), m_ext_teal)
	_add_box(self, Vector3(8.0, 0.5, 1.2), Vector3(0.25, 1.0, 1.8), m_ext_teal)
	_add_box(self, Vector3(8.0, 3.0, 1.2), Vector3(0.25, 0.8, 1.8), m_ext_teal)
	_build_breakable_window(Vector3(8.0, 1.8, 1.2), Vector3(1.8, 1.6, 0.08), 90.0)
	_add_box(self, Vector3(8.0, 1.7, 3.05), Vector3(0.25, 3.4, 1.9), m_ext_teal)

	# Back Wall (Z = -8.0, X = -8 .. 8) with Back Kitchen Door at X = -5.0
	_add_box(self, Vector3(-6.85, 1.7, -8.0), Vector3(2.3, 3.4, 0.25), m_ext_teal)
	_add_box(self, Vector3(-5.0, 2.9, -8.0), Vector3(1.4, 1.0, 0.25), m_ext_teal)
	_build_door(Vector3(-5.0, 0.0, -8.0), 0.0, "Задняя дверь", "", false, 0)
	_add_box(self, Vector3(1.85, 1.7, -8.0), Vector3(12.3, 3.4, 0.25), m_ext_teal)

	# === GROUND FLOOR INTERIOR WALLS ===
	# Living Room <-> Hallway Archway (X = 0.0, Z = -2 .. 4)
	_add_box(self, Vector3(0.0, 1.7, -0.75), Vector3(0.22, 3.4, 2.5), m_int_wall)
	_add_box(self, Vector3(0.0, 2.95, 1.75), Vector3(0.22, 0.9, 2.5), m_int_wall)
	_add_box(self, Vector3(0.0, 1.7, 3.5), Vector3(0.22, 3.4, 1.0), m_int_wall)

	# Kitchen <-> Living Room / Hallway wall (Z = -2.0, X = -8 .. 8)
	#   Kitchen Door at X = -4.0, Basement Door at X = 3.0
	_add_box(self, Vector3(-6.35, 1.7, -2.0), Vector3(3.3, 3.4, 0.22), m_int_wall)
	_add_box(self, Vector3(-4.0, 2.9, -2.0), Vector3(1.4, 1.0, 0.22), m_int_wall)
	_build_door(Vector3(-4.0, 0.0, -2.0), 0.0, "Дверь на кухню", "", false, 0)
	_add_box(self, Vector3(-0.5, 1.7, -2.0), Vector3(5.6, 3.4, 0.22), m_int_wall)
	#   Basement Door at X = 3.0 (Locked: Red Key + Power Off + 2 Wooden Planks!)
	_add_box(self, Vector3(3.0, 2.9, -2.0), Vector3(1.4, 1.0, 0.22), m_int_wall)
	_build_door(Vector3(3.0, 0.0, -2.0), 0.0, "Дверь в подвал", "red", true, 2)
	_add_box(self, Vector3(5.85, 1.7, -2.0), Vector3(4.3, 3.4, 0.22), m_int_wall)

	# Wall separating Kitchen from Basement Stairwell (X = 1.0, Z = -8 .. -2)
	_add_box(self, Vector3(1.0, 1.7, -5.0), Vector3(0.22, 3.4, 6.0), m_int_wall)
	# Wall separating Basement Stairwell from East edge (X = 5.2, Z = -8 .. -2)
	_add_box(self, Vector3(5.2, 1.7, -5.0), Vector3(0.22, 3.4, 6.0), m_int_wall)

	# === STAIRCASE TO 2ND FLOOR (X = 5.6 .. 7.8, Z = 3.4 -> -1.6) ===
	for i in range(11):
		var sy := 0.17 + i * 0.34
		var sz := 3.2 - i * 0.46
		_add_box(self, Vector3(6.7, sy - 0.12, sz), Vector3(2.1, 0.24, 0.48), m_floor, false)
	# Smooth ramp collider for seamless walking up/down!
	_add_ramp(Vector3(6.7, 1.82, 0.9), Vector3(2.1, 0.25, 6.2), Vector3(36.0, 0, 0), _mat("invis", Color(0,0,0,0), 1.0, 0.0, 0.0))

	# === 2ND FLOOR SLAB (Y = 3.55, leaving stairwell opening at X=5.4..8.0, Z=-2.0..3.6) ===
	_add_box(self, Vector3(-1.3, 3.55, -2.0), Vector3(13.4, 0.3, 12.2), m_floor)
	_add_box(self, Vector3(6.7, 3.55, -5.0), Vector3(2.6, 0.3, 6.0), m_floor)

	# === 2ND FLOOR EAST BALCONY / PORCH ROOF (X = 8.0 .. 10.6, Z = -2.0 .. 3.5, Y = 3.55) ===
	_add_box(self, Vector3(9.3, 3.55, 0.75), Vector3(2.6, 0.3, 5.5), m_roof)
	# Low railing on balcony
	_add_box(self, Vector3(10.5, 4.15, 0.75), Vector3(0.15, 0.9, 5.5), m_trim)

	# === 2ND FLOOR WALLS (Y = 3.7 .. 7.1) ===
	# Front Wall (Z = 4.0) with Breakable Window into Study at X = -4.5
	_add_box(self, Vector3(-6.7, 5.4, 4.0), Vector3(2.6, 3.4, 0.25), m_ext_peach)
	_add_box(self, Vector3(-4.5, 4.2, 4.0), Vector3(1.8, 1.0, 0.25), m_ext_peach)
	_add_box(self, Vector3(-4.5, 6.7, 4.0), Vector3(1.8, 0.8, 0.25), m_ext_peach)
	_build_breakable_window(Vector3(-4.5, 5.5, 4.0), Vector3(1.8, 1.6, 0.08), 0.0)
	_add_box(self, Vector3(2.2, 5.4, 4.0), Vector3(11.6, 3.4, 0.25), m_ext_peach)

	# West Wall (X = -8.0)
	_add_box(self, Vector3(-8.0, 5.4, -2.0), Vector3(0.25, 3.4, 12.2), m_ext_peach)
	# Back Wall (Z = -8.0)
	_add_box(self, Vector3(0.0, 5.4, -8.0), Vector3(16.2, 3.4, 0.25), m_ext_peach)
	# East Wall (X = 8.0) with Breakable Balcony Window at Z = 0.8!
	_add_box(self, Vector3(8.0, 5.4, -4.05), Vector3(0.25, 3.4, 7.9), m_ext_peach)
	_add_box(self, Vector3(8.0, 4.2, 0.8), Vector3(0.25, 1.0, 1.8), m_ext_peach)
	_add_box(self, Vector3(8.0, 6.7, 0.8), Vector3(0.25, 0.8, 1.8), m_ext_peach)
	_build_breakable_window(Vector3(8.0, 5.5, 0.8), Vector3(1.8, 1.6, 0.08), 90.0)
	_add_box(self, Vector3(8.0, 5.4, 2.85), Vector3(0.25, 3.4, 2.3), m_ext_peach)

	# 2nd Floor Interior Walls:
	# Study <-> Bedroom wall (Z = -1.2, X = -8 .. 0)
	_add_box(self, Vector3(-4.0, 5.4, -1.2), Vector3(8.0, 3.4, 0.22), m_int_wall)
	# Hallway / Landing separator (X = 0.0, Z = -8 .. 4):
	#   Bedroom Door at Z = -4.5 (unlocked), Study Door at Z = 1.5 (BLUE LOCKED!)
	_add_box(self, Vector3(0.0, 5.4, -6.6), Vector3(0.22, 3.4, 2.8), m_int_wall)
	_add_box(self, Vector3(0.0, 6.6, -4.5), Vector3(0.22, 1.0, 1.4), m_int_wall)
	_build_door(Vector3(0.0, 3.7, -4.5), 90.0, "Дверь в спальню", "", false, 0)
	_add_box(self, Vector3(0.0, 5.4, -1.5), Vector3(0.22, 3.4, 4.6), m_int_wall)
	_add_box(self, Vector3(0.0, 6.6, 1.5), Vector3(0.22, 1.0, 1.4), m_int_wall)
	_build_door(Vector3(0.0, 3.7, 1.5), 90.0, "Дверь в кабинет", "blue", false, 0)
	_add_box(self, Vector3(0.0, 5.4, 3.1), Vector3(0.22, 3.4, 1.8), m_int_wall)

	# Slanted Quirky Roof (Y = 7.1 .. 10.2)
	_add_box(self, Vector3(0, 7.2, -2.0), Vector3(16.6, 0.3, 12.6), m_floor)
	_add_ramp(Vector3(-4.2, 8.6, -2.0), Vector3(9.6, 0.35, 13.0), Vector3(0, 0, 26.0), m_roof)
	_add_ramp(Vector3(4.2, 8.6, -2.0), Vector3(9.6, 0.35, 13.0), Vector3(0, 0, -26.0), m_roof)
	# Brick chimney
	_add_box(self, Vector3(-5.2, 9.2, -5.0), Vector3(1.2, 4.2, 1.2), _mat("brick", Color(0.58, 0.25, 0.20)))

	# Interior warm ceiling lights
	for lp in [
		Vector3(-4.0, 3.1, 1.0),
		Vector3(4.0, 3.1, 1.0),
		Vector3(-4.0, 3.1, -5.0),
		Vector3(-4.0, 6.8, 1.5),
		Vector3(-4.0, 6.8, -4.5),
		Vector3(3.5, 6.8, 0.0)
	]:
		var l := OmniLight3D.new()
		l.position = lp
		l.light_color = Color(1.0, 0.88, 0.68)
		l.light_energy = 1.15
		l.omni_range = 8.5
		add_child(l)

func _build_basement() -> void:
	var m_conc := _mat("concrete", Color(0.32, 0.34, 0.38), 0.92)
	var m_dark := _mat("dark_conc", Color(0.18, 0.19, 0.22), 0.95)
	var m_step := _mat("conc_step", Color(0.42, 0.43, 0.46), 0.9)

	# Basement Stairs descending behind Basement Door (X = 1.2..5.0, Z = -2.2 -> -7.4, Y = 0 -> -3.6)
	for i in range(11):
		var sy := -0.18 - i * 0.34
		var sz := -2.3 - i * 0.46
		_add_box(self, Vector3(3.1, sy, sz), Vector3(3.6, 0.34, 0.5), m_step, false)
	_add_ramp(Vector3(3.1, -1.85, -4.7), Vector3(3.6, 0.25, 6.4), Vector3(-35.0, 0, 0), _mat("invis_b", Color(0,0,0,0), 1, 0, 0.0))

	# Basement Bunker Room (X = -3.0..5.2, Z = -14.0..-7.4, Y = -3.6 .. -0.2)
	_add_box(self, Vector3(1.1, -3.75, -10.7), Vector3(8.6, 0.3, 7.0), m_dark) # Floor
	_add_box(self, Vector3(1.1, -0.1, -10.8), Vector3(8.6, 0.3, 6.8), m_dark) # Ceiling
	_add_box(self, Vector3(-3.2, -1.9, -10.7), Vector3(0.3, 3.6, 7.0), m_conc) # West
	_add_box(self, Vector3(5.3, -1.9, -8.2), Vector3(0.3, 3.6, 12.2), m_conc) # East
	_add_box(self, Vector3(1.0, -1.9, -8.2), Vector3(0.3, 3.6, 12.2), m_conc) # Stair West cheek (stops at -7.4? wait keep tunnel open!)
	# Fix: remove cheek overlap in bunker! Let's replace cheek cleanly:
	# Actually X=1.0 is the wall down to Z=-7.4, so bunker opens West of X=1.0 only for Z<-7.4:
	# Wait: let's keep it clean by replacing that cheek with just Z=-7.4..-2.0:
	# (Already have X=1.0 upstairs; underground cheek Z=-7.4..-2.0:)
	# Let's remove the extra cheek and put a wall at Z=-7.4 from X=-3.2 to X=1.0
	_add_box(self, Vector3(-1.1, -1.9, -7.4), Vector3(4.2, 3.6, 0.3), m_conc)
	_add_box(self, Vector3(1.1, -1.9, -14.1), Vector3(8.6, 3.6, 0.3), m_conc) # Back wall

	# Eerie red emergency lights in basement
	for bp in [Vector3(3.1, -1.4, -5.2), Vector3(1.0, -0.8, -11.0)]:
		var bl := OmniLight3D.new()
		bl.position = bp
		bl.light_color = Color(1.0, 0.25, 0.2)
		bl.light_energy = 1.6
		bl.omni_range = 8.0
		add_child(bl)

	# Secret Glowing Exit Door at Z = -13.9, X = 1.0, Y = -3.6!
	var exit_node := Interactable.new()
	exit_node.kind = Interactable.Kind.BASEMENT_EXIT
	exit_node.display_name = "Тайная дверь подвала"
	exit_node.world_ref = self
	exit_node.position = Vector3(1.0, -3.6, -13.85)
	add_child(exit_node)
	_add_box(exit_node, Vector3(0, 1.15, 0), Vector3(1.6, 2.3, 0.22), _mat("vault_door", Color(0.32, 0.36, 0.42), 0.4, 0.7), true, 1 | 8)
	_add_box(exit_node, Vector3(0, 1.15, 0.14), Vector3(1.1, 1.8, 0.05), _mat("vault_glow", Color(0.95, 0.85, 0.25), 0.3, 0.2, 1.0, Color(0.95, 0.72, 0.15)), false)

func _build_door(pos: Vector3, rot_y_deg: float, label: String, lock_color: String, req_power_off: bool, planks: int) -> Interactable:
	var door := Interactable.new()
	door.kind = Interactable.Kind.DOOR
	door.display_name = label
	door.lock_type = lock_color
	door.requires_power_off = req_power_off
	door.blocked_planks = planks
	door.world_ref = self
	door.position = pos
	door.rotation_degrees.y = rot_y_deg
	add_child(door)
	doors.append(door)

	var pivot := Node3D.new()
	pivot.position = Vector3(-0.65, 0, 0)
	door.add_child(pivot)
	door.hinge_pivot = pivot

	var wood_col := Color(0.45, 0.26, 0.15) if lock_color == "" else (Color(0.2, 0.38, 0.78) if lock_color == "blue" else Color(0.68, 0.18, 0.18))
	_add_box(pivot, Vector3(0.65, 1.15, 0), Vector3(1.3, 2.3, 0.1), _mat("door_" + lock_color, wood_col, 0.75), true, 1 | 8)
	_add_box(pivot, Vector3(1.12, 1.08, 0), Vector3(0.14, 0.06, 0.18), _mat("knob", Color(0.9, 0.78, 0.25), 0.25, 0.9), false)

	if lock_color != "":
		var lvis := Node3D.new()
		lvis.position = Vector3(1.05, 1.08, 0.12)
		pivot.add_child(lvis)
		var lc := Color(0.2, 0.55, 1.0) if lock_color == "blue" else Color(1.0, 0.22, 0.22)
		_add_box(lvis, Vector3.ZERO, Vector3(0.22, 0.28, 0.1), _mat("pad_" + lock_color, lc, 0.3, 0.6, 1.0, lc * 0.4), false)
		door.lock_visual = lvis

	for i in range(planks):
		var pvis := _add_box(door, Vector3(0, 0.9 + i * 0.55, 0.12), Vector3(1.5, 0.18, 0.06), _mat("plank", Color(0.68, 0.48, 0.26)), false)
		pvis.rotation_degrees.z = -12.0 if i % 2 == 0 else 10.0
		door.plank_nodes.append(pvis)

	if req_power_off:
		var laser := Node3D.new()
		door.add_child(laser)
		for ly in [0.6, 1.2, 1.8]:
			_add_box(laser, Vector3(0, ly, 0.15), Vector3(1.35, 0.04, 0.04), _mat("laser", Color(1, 0.1, 0.1, 0.85), 0.2, 0.0, 0.85, Color(1, 0.1, 0.1)), false)
		door.laser_visual = laser

	return door

func _build_breakable_window(pos: Vector3, size: Vector3, rot_y_deg: float) -> void:
	var win := Interactable.new()
	win.kind = Interactable.Kind.WINDOW
	win.display_name = "Окно"
	win.world_ref = self
	win.position = pos
	win.rotation_degrees.y = rot_y_deg
	add_child(win)

	var m_glass := _mat("glass", Color(0.65, 0.88, 1.0, 0.42), 0.1, 0.1, 0.42)
	var pane := _add_box(win, Vector3.ZERO, size, m_glass, true, 1 | 8)
	pane.name = "GlassPane"
	# Window frame sill
	_add_box(win, Vector3(0, -size.y * 0.5, 0), Vector3(size.x + 0.15, 0.1, 0.28), _mat("trim", Color(0.95, 0.94, 0.90)), false)

func _build_closet(pos: Vector3, rot_y_deg: float) -> void:
	var cl := Interactable.new()
	cl.kind = Interactable.Kind.CLOSET
	cl.display_name = "Шкаф"
	cl.world_ref = self
	cl.position = pos
	cl.rotation_degrees.y = rot_y_deg
	add_child(cl)

	var m_cl := _mat("closet", Color(0.42, 0.25, 0.14), 0.8)
	_add_box(cl, Vector3(0, 1.15, -0.45), Vector3(1.2, 2.3, 0.12), m_cl, true, 1 | 8)
	_add_box(cl, Vector3(-0.55, 1.15, 0), Vector3(0.1, 2.3, 0.95), m_cl, true, 1 | 8)
	_add_box(cl, Vector3(0.55, 1.15, 0), Vector3(0.1, 2.3, 0.95), m_cl, true, 1 | 8)
	_add_box(cl, Vector3(0, 2.28, 0), Vector3(1.2, 0.1, 0.95), m_cl, true, 1 | 8)
	# Slatted front door visual (clickable)
	_add_box(cl, Vector3(0, 1.15, 0.44), Vector3(1.02, 2.1, 0.08), _mat("closet_door", Color(0.50, 0.31, 0.18)), true, 1 | 8)

	var basis := Basis(Vector3.UP, deg_to_rad(rot_y_deg))
	cl.hide_spot_pos = pos + basis * Vector3(0, 0.05, 0.0)
	cl.exit_spot_pos = pos + basis * Vector3(0, 0.05, 1.25)

func _build_yard_props_and_car() -> void:
	# Neighbor's Retro Blue Car in Driveway (X = -7.0, Z = 8.5)
	var car := Node3D.new()
	car.position = Vector3(-7.0, 0.0, 8.5)
	add_child(car)
	var m_car := _mat("car_blue", Color(0.22, 0.46, 0.78), 0.35, 0.4)
	var m_tire := _mat("tire", Color(0.12, 0.12, 0.14), 0.9)
	_add_box(car, Vector3(0, 0.65, 0), Vector3(2.0, 0.8, 4.1), m_car)
	_add_box(car, Vector3(0, 1.3, -0.2), Vector3(1.7, 0.65, 2.1), m_car)
	for wx in [-0.95, 0.95]:
		for wz in [-1.3, 1.3]:
			_add_box(car, Vector3(wx, 0.32, wz), Vector3(0.28, 0.64, 0.64), m_tire)

	# 3 Stackable Cardboard Boxes outside East Wall for 2nd-floor Balcony Shortcut!
	spawn_world_prop("cardboard_box", "Коробка", Vector3(9.4, 0.45, 2.5), Vector3.ZERO, false)
	spawn_world_prop("cardboard_box", "Коробка", Vector3(9.4, 0.45, 1.2), Vector3.ZERO, false)
	spawn_world_prop("cardboard_box", "Коробка", Vector3(9.4, 1.2, 2.5), Vector3.ZERO, false)

	# Trashcan & Plant by porch
	_place_furniture("trashcan.glb", Vector3(3.2, 0, 5.2), 0.0, 1.4)
	_place_furniture("pottedPlant.glb", Vector3(-1.8, 0.3, 5.2), 0.0, 1.2)

func _place_furniture(glb_name: String, pos: Vector3, rot_y_deg: float, scale_mult: float = 1.6, solid: bool = true) -> Node3D:
	var inst := AssetLoader.load_glb_scene("res://assets/models/furniture/" + glb_name)
	if inst == null:
		return null
	inst.position = pos
	inst.rotation_degrees.y = rot_y_deg
	inst.scale = Vector3(scale_mult, scale_mult, scale_mult)
	add_child(inst)
	if solid:
		var aabb := _compute_aabb(inst)
		if aabb.size.length() > 0.05:
			var sb := StaticBody3D.new()
			sb.collision_layer = 1
			var cs := CollisionShape3D.new()
			var bs := BoxShape3D.new()
			bs.size = aabb.size * scale_mult
			cs.shape = bs
			cs.position = aabb.get_center() * scale_mult
			sb.add_child(cs)
			inst.add_child(sb)
	return inst

func _compute_aabb(n: Node) -> AABB:
	var res := AABB()
	var first := true
	if n is MeshInstance3D and n.mesh:
		res = n.get_aabb()
		first = false
	for c in n.get_children():
		var ca := _compute_aabb(c)
		if ca.size.length() > 0.01:
			if first:
				res = ca
				first = false
			else:
				res = res.merge(ca)
	return res

func _build_furniture_and_puzzles() -> void:
	# Living Room (X = -8..0, Z = -2..4)
	_place_furniture("loungeSofa.glb", Vector3(-4.2, 0.08, 0.5), 180.0, 1.75)
	_place_furniture("tableCoffee.glb", Vector3(-4.2, 0.08, 2.0), 0.0, 1.7)
	_place_furniture("lampRoundFloor.glb", Vector3(-7.0, 0.08, -1.0), 0.0, 1.65)
	_place_furniture("coatRackStanding.glb", Vector3(-1.3, 0.08, 3.2), 0.0, 1.65)
	_build_closet(Vector3(-7.1, 0.08, 2.2), 90.0)

	# Interactive Vintage TV (Distraction #1)
	var tv := Interactable.new()
	tv.kind = Interactable.Kind.DISTRACTION
	tv.display_name = "Телевизор"
	tv.world_ref = self
	tv.position = Vector3(-4.2, 0.08, 3.3)
	tv.rotation_degrees.y = 180.0
	add_child(tv)
	var tv_m := AssetLoader.load_glb_scene("res://assets/models/furniture/televisionVintage.glb")
	if tv_m:
		tv_m.scale = Vector3(1.8, 1.8, 1.8)
		tv.add_child(tv_m)
	_add_box(tv, Vector3(0, 0.5, 0), Vector3(1.1, 1.0, 0.7), _mat("invis_tv", Color(0,0,0,0), 1,0,0), true, 1 | 8)
	tv.screen_mat = _mat("tv_scr", Color(0.15, 0.18, 0.22), 0.2)
	_add_box(tv, Vector3(0, 0.62, 0.36), Vector3(0.75, 0.5, 0.05), tv.screen_mat, false)
	distractions.append(tv)

	# Kitchen (X = -8..1, Z = -8..-2)
	_place_furniture("kitchenFridge.glb", Vector3(-7.1, 0.08, -3.2), 90.0, 1.85)
	_place_furniture("kitchenStove.glb", Vector3(-7.1, 0.08, -4.8), 90.0, 1.75)
	_place_furniture("kitchenCabinet.glb", Vector3(-7.1, 0.08, -6.5), 90.0, 1.75)
	_place_furniture("kitchenSink.glb", Vector3(-2.5, 0.08, -7.2), 0.0, 1.75)
	_place_furniture("table.glb", Vector3(-3.0, 0.08, -4.8), 0.0, 1.75)
	_place_furniture("chair.glb", Vector3(-1.8, 0.08, -4.8), -90.0, 1.65)
	_build_closet(Vector3(0.1, 0.08, -6.8), -90.0)

	# BLUE KEY on Kitchen Counter!
	spawn_world_prop("blue_key", "Синий ключ", Vector3(-6.8, 1.35, -6.5), Vector3.ZERO, false)
	# Throwable Apples on Kitchen Table!
	spawn_world_prop("apple", "Яблоко", Vector3(-3.1, 1.15, -4.6), Vector3.ZERO, false)
	spawn_world_prop("apple", "Яблоко", Vector3(-2.7, 1.15, -4.9), Vector3.ZERO, false)

	# Interactive Radio on Kitchen Table (Distraction #2)
	var rad := Interactable.new()
	rad.kind = Interactable.Kind.DISTRACTION
	rad.display_name = "Радио"
	rad.world_ref = self
	rad.position = Vector3(-3.3, 1.0, -5.0)
	add_child(rad)
	var rad_m := AssetLoader.load_glb_scene("res://assets/models/furniture/radio.glb")
	if rad_m:
		rad_m.scale = Vector3(1.8, 1.8, 1.8)
		rad.add_child(rad_m)
	_add_box(rad, Vector3(0, 0.25, 0), Vector3(0.55, 0.5, 0.4), _mat("invis_rad", Color(0,0,0,0), 1,0,0), true, 8)
	distractions.append(rad)

	# Upstairs Bedroom (Y = 3.7, X = -8..0, Z = -8..-1.2)
	_place_furniture("bedSingle.glb", Vector3(-3.5, 3.7, -6.6), 0.0, 1.75)
	_place_furniture("bookcaseClosed.glb", Vector3(-1.2, 3.7, -7.2), 0.0, 1.75)
	_place_furniture("desk.glb", Vector3(-6.8, 3.7, -4.2), 90.0, 1.7)
	_place_furniture("chairDesk.glb", Vector3(-5.5, 3.7, -4.2), -90.0, 1.7)
	_build_closet(Vector3(-7.1, 3.7, -6.9), 90.0)

	# CROWBAR on Upstairs Bedroom Desk!
	spawn_world_prop("crowbar", "Монтировка", Vector3(-6.7, 4.95, -4.2), Vector3.ZERO, false)

	# Upstairs Study (Y = 3.7, X = -8..0, Z = -1.2..4.0)
	_place_furniture("desk.glb", Vector3(-5.8, 3.7, 2.5), 180.0, 1.75)
	_place_furniture("chairDesk.glb", Vector3(-5.8, 3.7, 1.2), 0.0, 1.7)
	_place_furniture("bookcaseOpen.glb", Vector3(-1.5, 3.7, -0.5), 0.0, 1.75)

	# RED BASEMENT KEY on Study Desk!
	spawn_world_prop("red_key", "Красный ключ от подвала", Vector3(-5.8, 4.95, 2.5), Vector3.ZERO, false)

	# POWER BREAKER LEVER on West Wall of Study!
	var pwr := Interactable.new()
	pwr.kind = Interactable.Kind.POWER_SWITCH
	pwr.display_name = "Рубильник питания"
	pwr.world_ref = self
	pwr.position = Vector3(-7.78, 5.0, 1.2)
	add_child(pwr)
	_add_box(pwr, Vector3(0, 0, 0), Vector3(0.24, 0.75, 0.55), _mat("pwr_box", Color(0.28, 0.30, 0.34), 0.5, 0.6), true, 1 | 8)
	var p_piv := Node3D.new()
	p_piv.position = Vector3(0.14, 0, 0)
	pwr.add_child(p_piv)
	pwr.hinge_pivot = p_piv
	pwr.target_angle = 0.0
	_add_box(p_piv, Vector3(0.15, 0.15, 0), Vector3(0.08, 0.42, 0.08), _mat("lever", Color(0.9, 0.2, 0.2), 0.4, 0.5), false)
	var pl := OmniLight3D.new()
	pl.position = Vector3(0.3, 0.45, 0)
	pl.light_color = Color(1.0, 0.18, 0.15)
	pl.omni_range = 3.5
	pwr.add_child(pl)
	pwr.status_light = pl

	# Upstairs Kids/Toy Area (X = 0..5.2, Z = -8..-2)
	_place_furniture("bedBunk.glb", Vector3(2.8, 3.7, -6.5), 0.0, 1.6)
	_place_furniture("bear.glb", Vector3(1.2, 3.7, -3.5), 35.0, 1.8)
	spawn_world_prop("cardboard_box", "Коробка", Vector3(3.8, 4.1, -3.2), Vector3.ZERO, false)

	# Basement Bunker Props (Y = -3.6)
	_place_furniture("washer.glb", Vector3(-2.0, -3.6, -12.0), 90.0, 1.75)
	_place_furniture("cardboardBoxClosed.glb", Vector3(4.0, -3.6, -12.5), 15.0, 1.8)

func create_item_mesh(item_id: String) -> Node3D:
	var root := Node3D.new()
	if item_id == "cardboard_box":
		var m := AssetLoader.load_glb_scene("res://assets/models/furniture/cardboardBoxClosed.glb")
		if m:
			m.scale = Vector3(1.65, 1.65, 1.65)
			m.position = Vector3(0, -0.32, 0)
			root.add_child(m)
		else:
			_add_box(root, Vector3.ZERO, Vector3(0.68, 0.65, 0.68), _mat("cbox", Color(0.76, 0.56, 0.34)), false)
	elif item_id == "blue_key" or item_id == "red_key":
		var col := Color(0.2, 0.65, 1.0) if item_id == "blue_key" else Color(1.0, 0.2, 0.25)
		var mat := _mat("k_" + item_id, col, 0.25, 0.85, 1.0, col * 0.55)
		_add_box(root, Vector3(0, 0, -0.1), Vector3(0.18, 0.05, 0.18), mat, false)
		_add_box(root, Vector3(0, 0, 0.12), Vector3(0.06, 0.05, 0.28), mat, false)
		_add_box(root, Vector3(0.06, 0, 0.2), Vector3(0.08, 0.05, 0.06), mat, false)
	elif item_id == "crowbar":
		var mat_r := _mat("cbar", Color(0.82, 0.18, 0.18), 0.35, 0.7)
		_add_box(root, Vector3(0, 0, 0), Vector3(0.06, 0.06, 0.72), mat_r, false)
		_add_box(root, Vector3(0.08, 0, -0.34), Vector3(0.16, 0.06, 0.1), mat_r, false)
	elif item_id == "apple":
		var mi := MeshInstance3D.new()
		var sm := SphereMesh.new()
		sm.radius = 0.16
		sm.height = 0.3
		mi.mesh = sm
		mi.material_override = _mat("apple", Color(0.9, 0.18, 0.16), 0.3)
		root.add_child(mi)
	return root

func spawn_world_prop(item_id: String, dname: String, pos: Vector3, throw_vel: Vector3, is_throw: bool) -> void:
	if is_throw:
		var rb := RigidBody3D.new()
		rb.position = pos
		rb.mass = 1.5
		rb.linear_velocity = throw_vel
		rb.collision_layer = 8
		rb.collision_mask = 1
		rb.contact_monitor = true
		rb.max_contacts_reported = 4
		var cs := CollisionShape3D.new()
		var bs := BoxShape3D.new()
		bs.size = Vector3(0.65, 0.62, 0.65) if item_id == "cardboard_box" else Vector3(0.32, 0.32, 0.32)
		cs.shape = bs
		rb.add_child(cs)
		rb.add_child(create_item_mesh(item_id))
		add_child(rb)

		rb.body_entered.connect(func(body: Node):
			if not is_instance_valid(rb):
				return
			var p = body.get_parent()
			if p is Interactable and p.kind == Interactable.Kind.WINDOW and not p.is_broken:
				p.shatter_window()
			elif rb.linear_velocity.length() > 3.5:
				AudioMgr.play_sfx_3d("drop_leather.ogg", rb.global_position, get_player_pos(), 18.0)
				alert_neighbor_noise(rb.global_position, 16.0)
		)
		_active_thrown.append({"rb": rb, "id": item_id, "name": dname, "t": 0.0})
	else:
		var item := Interactable.new()
		item.kind = Interactable.Kind.PICKUP
		item.item_id = item_id
		item.display_name = dname
		item.world_ref = self
		item.position = pos
		add_child(item)
		item.add_child(create_item_mesh(item_id))

		var sb := StaticBody3D.new()
		sb.collision_layer = (1 | 8) if item_id == "cardboard_box" else 8
		var cs := CollisionShape3D.new()
		var bs := BoxShape3D.new()
		bs.size = Vector3(0.72, 0.68, 0.72) if item_id == "cardboard_box" else Vector3(0.45, 0.4, 0.45)
		cs.shape = bs
		sb.add_child(cs)
		item.add_child(sb)

func _process(delta: float) -> void:
	for i in range(_active_thrown.size() - 1, -1, -1):
		var d = _active_thrown[i]
		var rb: RigidBody3D = d["rb"]
		if not is_instance_valid(rb):
			_active_thrown.remove_at(i)
			continue
		d["t"] += delta
		if d["t"] > 1.35 and rb.linear_velocity.length() < 0.4:
			var p := rb.global_position
			var id: String = d["id"]
			var nm: String = d["name"]
			rb.queue_free()
			_active_thrown.remove_at(i)
			spawn_world_prop(id, nm, p, Vector3.ZERO, false)

func _build_neighbor() -> void:
	neighbor = NeighborAI.new()
	neighbor.world_ref = self
	neighbor.position = Vector3(-3.5, 0.1, 0.5)
	add_child(neighbor)

	var pts: Array[Vector3] = [
		Vector3(-3.5, 0.1, 1.5),  # 0: Living Room
		Vector3(0.0, 0.1, 1.8),   # 1: Archway
		Vector3(3.2, 0.1, 1.5),   # 2: Hallway
		Vector3(0.0, 0.1, 4.0),   # 3: Front Door
		Vector3(0.0, 0.1, 7.8),   # 4: Front Yard
		Vector3(-6.0, 0.1, 7.5),  # 5: Driveway
		Vector3(-4.0, 0.1, -2.0), # 6: Kitchen Door
		Vector3(-4.5, 0.1, -5.0), # 7: Kitchen Center
		Vector3(-5.0, 0.1, -8.0), # 8: Back Door
		Vector3(-5.0, 0.1, -9.8), # 9: Back Yard
		Vector3(6.7, 0.1, 3.3),   # 10: Stairs Bottom
		Vector3(6.7, 3.8, -1.6),  # 11: Stairs Top
		Vector3(3.0, 3.8, 1.5),   # 12: 2F Landing Front
		Vector3(3.0, 3.8, -4.5),  # 13: 2F Landing Back
		Vector3(-3.5, 3.8, 1.5),  # 14: 2F Study
		Vector3(-3.5, 3.8, -4.5), # 15: 2F Bedroom
		Vector3(9.5, 0.1, 5.0),   # 16: East Yard
	]
	var edges := [
		[0, 1], [1, 2], [1, 3], [3, 4], [4, 5], [4, 16],
		[0, 6], [6, 7], [7, 8], [8, 9],
		[2, 10], [10, 11], [11, 12], [11, 13], [12, 13],
		[12, 14], [13, 15], [2, 3], [5, 0]
	]
	var patrols: Array[int] = [0, 2, 4, 5, 7, 9, 12, 15, 16]
	neighbor.setup_waypoints(pts, edges, patrols)
