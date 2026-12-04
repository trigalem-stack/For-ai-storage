extends Node3D

enum Kind {
	DOOR,
	WINDOW,
	CLOSET,
	POWER_SWITCH,
	DISTRACTION,
	PICKUP,
	BASEMENT_EXIT,
	PLANK_BARRICADE
}

@export var kind: Kind = Kind.DOOR
@export var display_name: String = "Предмет"
@export var item_id: String = ""
@export var lock_type: String = "" # "", "blue", "red"
@export var requires_power_off: bool = false
@export var blocked_planks: int = 0
@export var is_open: bool = false
@export var is_broken: bool = false
@export var is_active: bool = false

var hinge_pivot: Node3D = null
var target_angle: float = 0.0
var open_angle: float = 1.55
var world_ref: Node = null
var distraction_timer: float = 0.0
var plank_nodes: Array[Node3D] = []
var lock_visual: Node3D = null
var laser_visual: Node3D = null
var status_light: OmniLight3D = null
var screen_mat: StandardMaterial3D = null
var hide_spot_pos: Vector3 = Vector3.ZERO
var exit_spot_pos: Vector3 = Vector3.ZERO

func _process(delta: float) -> void:
	if hinge_pivot != null:
		var cur_y := hinge_pivot.rotation.y
		hinge_pivot.rotation.y = lerp_angle(cur_y, target_angle, clampf(delta * 8.0, 0.0, 1.0))
	if kind == Kind.DISTRACTION and is_active:
		distraction_timer -= delta
		if distraction_timer <= 0.0:
			distraction_timer = 1.6
			if world_ref and world_ref.has_method("alert_neighbor_noise"):
				world_ref.alert_neighbor_noise(global_position, 15.0)
			if AudioMgr:
				var ppos: Vector3 = world_ref.get_player_pos() if world_ref else global_position
				AudioMgr.play_sfx_3d("tv_static.wav", global_position, ppos, 14.0, 1.0)
	if kind == Kind.DOOR and requires_power_off and laser_visual != null:
		var power_off: bool = world_ref.basement_power_disabled if world_ref else false
		laser_visual.visible = not power_off

func get_prompt(player: Node) -> String:
	match kind:
		Kind.PICKUP:
			return "Взять: " + display_name
		Kind.DOOR:
			if blocked_planks > 0:
				if player and player.has_method("get_held_item_id") and player.get_held_item_id() == "crowbar":
					return "Оторвать доски монтировкой (%d)" % blocked_planks
				return "Заколочено досками (нужна монтировка)"
			if requires_power_off and world_ref and not world_ref.basement_power_disabled:
				return "Заблокировано питанием (отключи рубильник на 2 этаже)"
			if lock_type != "":
				var need_id := lock_type + "_key"
				if player and player.has_method("has_item") and player.has_item(need_id):
					return "Открыть замóк (%s)" % ("Синий ключ" if lock_type == "blue" else "Красный ключ")
				return "Заперто (%s)" % ("нужен Синий ключ" if lock_type == "blue" else "нужен Красный ключ")
			return "Закрыть дверь" if is_open else "Открыть дверь"
		Kind.WINDOW:
			if is_broken:
				return ""
			if player and player.has_method("get_held_item_id") and player.get_held_item_id() != "":
				return "Разбить окно"
			return "Окно (кинь предмет, чтобы разбить)"
		Kind.CLOSET:
			if player and player.is_hiding:
				return "Выйти из шкафа"
			return "Спрятаться в шкафу"
		Kind.POWER_SWITCH:
			if world_ref and world_ref.basement_power_disabled:
				return "Питание подвала отключено"
			return "Отключить питание подвала"
		Kind.DISTRACTION:
			return ("Выключить " if is_active else "Включить ") + display_name
		Kind.BASEMENT_EXIT:
			return "Открыть тайную дверь подвала (Финал Акта 1)"
	return ""

func interact(player: Node) -> void:
	match kind:
		Kind.PICKUP:
			if player and player.has_method("pickup_item"):
				if player.pickup_item(item_id, display_name, self):
					if item_id.ends_with("key") or item_id == "crowbar":
						AudioMgr.play_sfx("key_pickup.wav", -3.0)
					else:
						AudioMgr.play_sfx("drop_leather.ogg", -5.0)
		Kind.DOOR:
			if blocked_planks > 0:
				if player and player.get_held_item_id() == "crowbar":
					blocked_planks -= 1
					if plank_nodes.size() > 0:
						var pn = plank_nodes.pop_back()
						if is_instance_valid(pn):
							pn.queue_free()
					AudioMgr.play_sfx("plank_break.wav", -2.0)
					if world_ref:
						world_ref.alert_neighbor_noise(global_position, 14.0)
						world_ref.show_toast("Доска оторвана!" if blocked_planks > 0 else "Все доски сняты!")
				else:
					AudioMgr.play_sfx("door_locked.wav", -4.0)
					if world_ref:
						world_ref.show_toast("Дверь заколочена! Найди монтировку.")
				return
			if requires_power_off and world_ref and not world_ref.basement_power_disabled:
				AudioMgr.play_sfx("alarm_buzz.wav", -4.0)
				world_ref.show_toast("Сработала защита! Отключи рубильник в кабинете на 2 этаже.")
				return
			if lock_type != "":
				var need_id := lock_type + "_key"
				if player and player.has_item(need_id):
					lock_type = ""
					if is_instance_valid(lock_visual):
						lock_visual.queue_free()
					AudioMgr.play_sfx("metal_latch.ogg", -2.0)
					if world_ref:
						world_ref.show_toast("Замок открыт!")
					toggle_door(true)
				else:
					AudioMgr.play_sfx("door_locked.wav", -4.0)
					if world_ref:
						world_ref.show_toast("Нужен " + ("Синий ключ (на кухне)" if lock_type == "blue" else "Красный ключ (в кабинете 2 этажа)"))
				return
			toggle_door(not is_open)
		Kind.WINDOW:
			if not is_broken and player and player.get_held_item_id() != "":
				shatter_window()
		Kind.CLOSET:
			if player and player.has_method("toggle_hide_in_closet"):
				player.toggle_hide_in_closet(self)
				AudioMgr.play_sfx("creak_1.ogg", -5.0)
		Kind.POWER_SWITCH:
			if world_ref and not world_ref.basement_power_disabled:
				world_ref.disable_basement_power()
				is_active = true
				target_angle = -0.8
				AudioMgr.play_sfx("power_hum.wav", -2.0)
				if status_light:
					status_light.light_color = Color(0.2, 1.0, 0.35)
				world_ref.show_toast("Питание подвала отключено! Осталось открыть замок подвала.")
		Kind.DISTRACTION:
			is_active = not is_active
			AudioMgr.play_sfx("metal_click.ogg", -3.0)
			if screen_mat:
				screen_mat.emission_enabled = is_active
				screen_mat.emission = Color(0.45, 0.72, 1.0) if is_active else Color.BLACK
			if is_active and world_ref:
				distraction_timer = 0.2
				world_ref.alert_neighbor_noise(global_position, 18.0)
				world_ref.show_toast(display_name + " включён — Сосед идёт проверить шум!")
		Kind.BASEMENT_EXIT:
			if world_ref:
				world_ref.trigger_victory()

func toggle_door(open_state: bool) -> void:
	is_open = open_state
	target_angle = open_angle if is_open else 0.0
	if AudioMgr and world_ref:
		var sfx := "door_open_1.ogg" if is_open else "door_close_1.ogg"
		AudioMgr.play_sfx_3d(sfx, global_position, world_ref.get_player_pos(), 18.0)

func neighbor_open_door() -> bool:
	if kind != Kind.DOOR:
		return false
	if blocked_planks > 0 or lock_type == "red" or (requires_power_off and world_ref and not world_ref.basement_power_disabled):
		return false
	if not is_open:
		toggle_door(true)
	return true

func shatter_window() -> void:
	if is_broken:
		return
	is_broken = true
	for child in get_children():
		if child.name == "GlassPane" or child.name == "GlassBody":
			child.queue_free()
	if AudioMgr and world_ref:
		AudioMgr.play_sfx_3d("glass_break.wav", global_position, world_ref.get_player_pos(), 28.0)
		world_ref.alert_neighbor_noise(global_position, 24.0)
		world_ref.show_toast("Стекло разбито! Осторожно — Сосед услышал звон!")
