extends CanvasLayer

var player: Node = null
var world_ref: Node = null
var main_ref: Node = null

# Touch tracking
var joy_finger: int = -1
var joy_origin: Vector2 = Vector2.ZERO
var joy_current: Vector2 = Vector2.ZERO
const JOY_RADIUS := 78.0

var look_finger: int = -1
var look_last: Vector2 = Vector2.ZERO

var joy_draw: Control
var btn_jump: Button
var btn_crouch: Button
var btn_interact: Button
var btn_throw: Button
var btn_place: Button
var btn_pause: Button
var slot_buttons: Array[Button] = []

var lbl_prompt: Label
var lbl_toast: Label
var toast_timer: float = 0.0
var lbl_status: Label
var lbl_objective: Label
var danger_vignette: ColorRect

var overlay_title: PanelContainer
var overlay_caught: PanelContainer
var overlay_victory: PanelContainer
var overlay_pause: PanelContainer
var lbl_victory_stats: Label
var sens_slider: HSlider

func _ready() -> void:
	layer = 10
	_build_ui()

func _make_style(bg: Color, border: Color = Color(1,1,1,0.22), radius: int = 14) -> StyleBoxFlat:
	var sb := StyleBoxFlat.new()
	sb.bg_color = bg
	sb.border_color = border
	sb.set_border_width_all(2)
	sb.set_corner_radius_all(radius)
	sb.content_margin_left = 10
	sb.content_margin_right = 10
	sb.content_margin_top = 6
	sb.content_margin_bottom = 6
	return sb

func _build_ui() -> void:
	var root := Control.new()
	root.set_anchors_preset(Control.PRESET_FULL_RECT)
	root.mouse_filter = Control.MOUSE_FILTER_IGNORE
	add_child(root)

	# Danger Vignette
	danger_vignette = ColorRect.new()
	danger_vignette.set_anchors_preset(Control.PRESET_FULL_RECT)
	danger_vignette.color = Color(0.85, 0.05, 0.05, 0.0)
	danger_vignette.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(danger_vignette)

	# Center Crosshair
	var cross := ColorRect.new()
	cross.color = Color(1, 1, 1, 0.85)
	cross.size = Vector2(8, 8)
	cross.set_anchors_preset(Control.PRESET_CENTER)
	cross.position = Vector2(-4, -4)
	cross.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(cross)

	# Prompt Label under crosshair
	lbl_prompt = Label.new()
	lbl_prompt.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_prompt.set_anchors_preset(Control.PRESET_CENTER)
	lbl_prompt.position = Vector2(-220, 26)
	lbl_prompt.size = Vector2(440, 36)
	lbl_prompt.add_theme_font_size_override("font_size", 20)
	lbl_prompt.add_theme_color_override("font_outline_color", Color.BLACK)
	lbl_prompt.add_theme_constant_override("outline_size", 5)
	lbl_prompt.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(lbl_prompt)

	# Toast Notification
	lbl_toast = Label.new()
	lbl_toast.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_toast.set_anchors_preset(Control.PRESET_TOP_WIDE)
	lbl_toast.position = Vector2(180, 68)
	lbl_toast.size = Vector2(920, 42)
	lbl_toast.add_theme_font_size_override("font_size", 22)
	lbl_toast.add_theme_color_override("font_color", Color(1.0, 0.92, 0.45))
	lbl_toast.add_theme_color_override("font_outline_color", Color.BLACK)
	lbl_toast.add_theme_constant_override("outline_size", 5)
	lbl_toast.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(lbl_toast)

	# Top Left Objective Pill
	var obj_panel := PanelContainer.new()
	obj_panel.position = Vector2(16, 14)
	obj_panel.add_theme_stylebox_override("panel", _make_style(Color(0.08, 0.09, 0.14, 0.72)))
	obj_panel.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(obj_panel)
	lbl_objective = Label.new()
	lbl_objective.text = "Цель: Проникни в дом Соседа и открой подвал"
	lbl_objective.add_theme_font_size_override("font_size", 16)
	obj_panel.add_child(lbl_objective)

	# Top Center Status Badge
	var st_panel := PanelContainer.new()
	st_panel.set_anchors_preset(Control.PRESET_TOP_RIGHT)
	st_panel.position = Vector2(-270, 14)
	st_panel.size = Vector2(185, 42)
	st_panel.add_theme_stylebox_override("panel", _make_style(Color(0.08, 0.09, 0.14, 0.75)))
	st_panel.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(st_panel)
	lbl_status = Label.new()
	lbl_status.text = "Сосед: Спокоен"
	lbl_status.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_status.add_theme_font_size_override("font_size", 16)
	st_panel.add_child(lbl_status)

	# Pause Button (Top Right)
	btn_pause = Button.new()
	btn_pause.text = "II"
	btn_pause.set_anchors_preset(Control.PRESET_TOP_RIGHT)
	btn_pause.position = Vector2(-72, 14)
	btn_pause.size = Vector2(56, 46)
	btn_pause.add_theme_font_size_override("font_size", 20)
	btn_pause.add_theme_stylebox_override("normal", _make_style(Color(0.15, 0.17, 0.24, 0.85)))
	btn_pause.pressed.connect(func(): _toggle_pause(true))
	root.add_child(btn_pause)

	# Virtual Joystick Visual (Bottom Left)
	joy_draw = Control.new()
	joy_draw.set_anchors_preset(Control.PRESET_BOTTOM_LEFT)
	joy_draw.position = Vector2(40, -230)
	joy_draw.size = Vector2(200, 200)
	joy_draw.mouse_filter = Control.MOUSE_FILTER_IGNORE
	joy_draw.draw.connect(_on_joy_draw)
	root.add_child(joy_draw)

	# Action Buttons (Bottom Right)
	btn_jump = _make_action_btn("ПРЫЖОК", Vector2(-150, -145), Vector2(126, 72), Color(0.2, 0.52, 0.88, 0.82))
	btn_jump.pressed.connect(func():
		if player: player.trigger_jump()
	)
	root.add_child(btn_jump)

	btn_crouch = _make_action_btn("ПРИСЕСТЬ", Vector2(-290, -110), Vector2(124, 58), Color(0.24, 0.28, 0.36, 0.82))
	btn_crouch.pressed.connect(func():
		if player: player.toggle_crouch()
	)
	root.add_child(btn_crouch)

	btn_interact = _make_action_btn("ДЕЙСТВИЕ", Vector2(-165, -245), Vector2(142, 74), Color(0.92, 0.58, 0.14, 0.88))
	btn_interact.pressed.connect(func():
		if player: player.trigger_interact()
	)
	root.add_child(btn_interact)

	btn_throw = _make_action_btn("КИНУТЬ", Vector2(-315, -205), Vector2(132, 60), Color(0.82, 0.28, 0.25, 0.85))
	btn_throw.pressed.connect(func():
		if player: player.trigger_throw(true)
	)
	root.add_child(btn_throw)

	btn_place = _make_action_btn("ПОСТАВИТЬ", Vector2(-315, -275), Vector2(132, 54), Color(0.28, 0.65, 0.42, 0.85))
	btn_place.pressed.connect(func():
		if player: player.trigger_throw(false)
	)
	root.add_child(btn_place)

	# 4-Slot Bottom Inventory Bar
	var bar := HBoxContainer.new()
	bar.set_anchors_preset(Control.PRESET_BOTTOM_WIDE)
	bar.alignment = BoxContainer.ALIGNMENT_CENTER
	bar.position = Vector2(0, -74)
	bar.size = Vector2(1280, 62)
	bar.add_theme_constant_override("separation", 10)
	bar.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(bar)

	for i in range(4):
		var sb := Button.new()
		sb.custom_minimum_size = Vector2(118, 54)
		sb.text = "[%d] Пусто" % (i + 1)
		sb.add_theme_font_size_override("font_size", 14)
		sb.add_theme_stylebox_override("normal", _make_style(Color(0.1, 0.12, 0.18, 0.78)))
		var idx := i
		sb.pressed.connect(func():
			if player: player.select_slot(idx)
		)
		bar.add_child(sb)
		slot_buttons.append(sb)

	_build_overlays(root)

func _make_action_btn(txt: String, offset: Vector2, sz: Vector2, bg: Color) -> Button:
	var b := Button.new()
	b.text = txt
	b.set_anchors_preset(Control.PRESET_BOTTOM_RIGHT)
	b.position = offset
	b.size = sz
	b.add_theme_font_size_override("font_size", 16)
	b.add_theme_stylebox_override("normal", _make_style(bg, Color(1,1,1,0.38), 18))
	b.add_theme_stylebox_override("pressed", _make_style(bg.lightened(0.2), Color.WHITE, 18))
	return b

func _build_overlays(root: Control) -> void:
	# 1. Title Screen
	overlay_title = _make_center_overlay(root, Color(0.06, 0.08, 0.14, 0.90))
	var tv := VBoxContainer.new()
	tv.add_theme_constant_override("separation", 14)
	overlay_title.add_child(tv)
	var t1 := Label.new()
	t1.text = "ПРИВЕТ, СОСЕД — АКТ 1"
	t1.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	t1.add_theme_font_size_override("font_size", 36)
	t1.add_theme_color_override("font_color", Color(1.0, 0.82, 0.25))
	tv.add_child(t1)
	var t2 := Label.new()
	t2.text = "Проберись в дом мистера Питерсона и раскрой тайну подвала!\n• Левая половина экрана — джойстик (до края = бег)\n• Правая половина — обзор камерой\n• Прячься в шкафах, отвлекай Соседа ТВ/радио, ставь коробки, чтобы залезть на 2 этаж!"
	t2.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	t2.add_theme_font_size_override("font_size", 18)
	tv.add_child(t2)
	var btn_start := Button.new()
	btn_start.text = "НАЧАТЬ ИГРУ"
	btn_start.custom_minimum_size = Vector2(260, 58)
	btn_start.add_theme_font_size_override("font_size", 24)
	btn_start.add_theme_stylebox_override("normal", _make_style(Color(0.88, 0.45, 0.12), Color.WHITE, 16))
	btn_start.pressed.connect(func():
		overlay_title.visible = false
		if main_ref and main_ref.has_method("start_game"):
			main_ref.start_game()
	)
	tv.add_child(btn_start)

	# 2. Caught Overlay
	overlay_caught = _make_center_overlay(root, Color(0.28, 0.03, 0.03, 0.88))
	overlay_caught.visible = false
	var cv := VBoxContainer.new()
	cv.add_theme_constant_override("separation", 16)
	overlay_caught.add_child(cv)
	var c1 := Label.new()
	c1.text = "СОСЕД ПОЙМАЛ ТЕБЯ!"
	c1.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	c1.add_theme_font_size_override("font_size", 36)
	c1.add_theme_color_override("font_color", Color(1.0, 0.35, 0.3))
	cv.add_child(c1)
	var c2 := Label.new()
	c2.text = "Открытые замки и снятые доски сохранились. Попробуй снова!"
	c2.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	c2.add_theme_font_size_override("font_size", 18)
	cv.add_child(c2)
	var btn_respawn := Button.new()
	btn_respawn.text = "ПРОДОЛЖИТЬ"
	btn_respawn.custom_minimum_size = Vector2(240, 56)
	btn_respawn.add_theme_font_size_override("font_size", 22)
	btn_respawn.add_theme_stylebox_override("normal", _make_style(Color(0.75, 0.2, 0.2), Color.WHITE, 14))
	btn_respawn.pressed.connect(func():
		overlay_caught.visible = false
		if main_ref and main_ref.has_method("respawn_after_catch"):
			main_ref.respawn_after_catch()
	)
	cv.add_child(btn_respawn)

	# 3. Victory Overlay
	overlay_victory = _make_center_overlay(root, Color(0.04, 0.14, 0.08, 0.92))
	overlay_victory.visible = false
	var vv := VBoxContainer.new()
	vv.add_theme_constant_override("separation", 14)
	overlay_victory.add_child(vv)
	var v1 := Label.new()
	v1.text = "АКТ 1 ПРОЙДЕН!"
	v1.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	v1.add_theme_font_size_override("font_size", 38)
	v1.add_theme_color_override("font_color", Color(0.4, 1.0, 0.55))
	vv.add_child(v1)
	lbl_victory_stats = Label.new()
	lbl_victory_stats.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	lbl_victory_stats.add_theme_font_size_override("font_size", 20)
	vv.add_child(lbl_victory_stats)
	var btn_replay := Button.new()
	btn_replay.text = "ИГРАТЬ СНОВА"
	btn_replay.custom_minimum_size = Vector2(240, 56)
	btn_replay.add_theme_font_size_override("font_size", 22)
	btn_replay.add_theme_stylebox_override("normal", _make_style(Color(0.2, 0.65, 0.35), Color.WHITE, 14))
	btn_replay.pressed.connect(func():
		get_tree().reload_current_scene()
	)
	vv.add_child(btn_replay)

	# 4. Pause Overlay
	overlay_pause = _make_center_overlay(root, Color(0.06, 0.08, 0.12, 0.90))
	overlay_pause.visible = false
	var pv := VBoxContainer.new()
	pv.add_theme_constant_override("separation", 12)
	overlay_pause.add_child(pv)
	var p1 := Label.new()
	p1.text = "ПАУЗА"
	p1.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	p1.add_theme_font_size_override("font_size", 30)
	pv.add_child(p1)
	var sl_lbl := Label.new()
	sl_lbl.text = "Чувствительность камеры"
	sl_lbl.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	pv.add_child(sl_lbl)
	sens_slider = HSlider.new()
	sens_slider.min_value = 0.0015
	sens_slider.max_value = 0.010
	sens_slider.step = 0.0005
	sens_slider.value = 0.0042
	sens_slider.custom_minimum_size = Vector2(280, 32)
	sens_slider.value_changed.connect(func(v: float):
		if player: player.touch_sensitivity = v
	)
	pv.add_child(sens_slider)
	var btn_res := Button.new()
	btn_res.text = "ПРОДОЛЖИТЬ"
	btn_res.custom_minimum_size = Vector2(240, 48)
	btn_res.pressed.connect(func(): _toggle_pause(false))
	pv.add_child(btn_res)
	var btn_rst := Button.new()
	btn_rst.text = "ЗАНОВО"
	btn_rst.custom_minimum_size = Vector2(240, 48)
	btn_rst.pressed.connect(func(): get_tree().reload_current_scene())
	pv.add_child(btn_rst)

func _make_center_overlay(root: Control, bg: Color) -> PanelContainer:
	var pc := PanelContainer.new()
	pc.set_anchors_preset(Control.PRESET_CENTER)
	pc.position = Vector2(-340, -175)
	pc.size = Vector2(680, 350)
	pc.add_theme_stylebox_override("panel", _make_style(bg, Color(1,1,1,0.35), 22))
	root.add_child(pc)
	return pc

func _toggle_pause(show: bool) -> void:
	overlay_pause.visible = show
	if player:
		player.frozen = show
	if world_ref and world_ref.neighbor:
		world_ref.neighbor.freeze_ai = show

func _on_joy_draw() -> void:
	var center := Vector2(100, 100)
	joy_draw.draw_circle(center, JOY_RADIUS, Color(1, 1, 1, 0.14))
	joy_draw.draw_arc(center, JOY_RADIUS, 0, TAU, 32, Color(1, 1, 1, 0.42), 3.0)
	var knob := center
	if joy_finger != -1:
		var delta := joy_current - joy_origin
		if delta.length() > JOY_RADIUS:
			delta = delta.normalized() * JOY_RADIUS
		knob = center + delta
	joy_draw.draw_circle(knob, 30.0, Color(1, 1, 1, 0.55))

func _is_over_button(pos: Vector2) -> bool:
	for b in [btn_jump, btn_crouch, btn_interact, btn_throw, btn_place, btn_pause]:
		if b and b.visible and b.get_global_rect().has_point(pos):
			return true
	for sb in slot_buttons:
		if sb and sb.visible and sb.get_global_rect().has_point(pos):
			return true
	return false

func _input(event: InputEvent) -> void:
	if overlay_title.visible or overlay_caught.visible or overlay_victory.visible or overlay_pause.visible:
		return
	var vp_w := get_viewport().get_visible_rect().size.x
	if event is InputEventScreenTouch:
		var st := event as InputEventScreenTouch
		if st.pressed:
			if _is_over_button(st.position):
				return
			if st.position.x < vp_w * 0.44 and joy_finger == -1:
				joy_finger = st.index
				joy_origin = st.position
				joy_current = st.position
				joy_draw.queue_redraw()
			elif st.position.x >= vp_w * 0.44 and look_finger == -1:
				look_finger = st.index
				look_last = st.position
		else:
			if st.index == joy_finger:
				joy_finger = -1
				if player:
					player.touch_move_vec = Vector2.ZERO
					player.touch_sprint = false
				joy_draw.queue_redraw()
			elif st.index == look_finger:
				look_finger = -1
	elif event is InputEventScreenDrag:
		var sd := event as InputEventScreenDrag
		if sd.index == joy_finger:
			joy_current = sd.position
			var delta := joy_current - joy_origin
			var len_d := delta.length()
			if player:
				if len_d > 8.0:
					var clamped := delta / JOY_RADIUS
					if clamped.length() > 1.0:
						clamped = clamped.normalized()
					player.touch_move_vec = clamped
					player.touch_sprint = len_d > JOY_RADIUS * 0.82
				else:
					player.touch_move_vec = Vector2.ZERO
					player.touch_sprint = false
			joy_draw.queue_redraw()
		elif sd.index == look_finger:
			var d := sd.position - look_last
			look_last = sd.position
			if player:
				player.apply_look_delta(d.x, d.y)

func _process(delta: float) -> void:
	if toast_timer > 0.0:
		toast_timer -= delta
		if toast_timer <= 0.0:
			lbl_toast.text = ""

	if world_ref and world_ref.neighbor:
		var n = world_ref.neighbor
		if n.state == 2:
			lbl_status.text = "ПОГОНЯ!"
			lbl_status.add_theme_color_override("font_color", Color(1.0, 0.25, 0.2))
			var pulse := 0.22 + 0.14 * sin(Time.get_ticks_msec() * 0.012)
			danger_vignette.color = Color(0.85, 0.05, 0.05, pulse)
		elif n.state == 1:
			lbl_status.text = "Подозрение ?"
			lbl_status.add_theme_color_override("font_color", Color(1.0, 0.85, 0.25))
			danger_vignette.color = Color(0.85, 0.05, 0.05, 0.0)
		else:
			lbl_status.text = "Сосед: Спокоен"
			lbl_status.add_theme_color_override("font_color", Color(0.45, 0.95, 0.55))
			danger_vignette.color = Color(0.85, 0.05, 0.05, 0.0)

	if player:
		btn_crouch.text = "ВСТАТЬ" if player.is_crouching else "ПРИСЕСТЬ"
		var held: String = player.get_held_item_id()
		btn_throw.visible = (held != "")
		btn_place.visible = (held == "cardboard_box")

func set_interact_prompt(txt: String) -> void:
	lbl_prompt.text = txt
	btn_interact.modulate = Color(1.15, 1.15, 1.15) if txt != "" else Color(0.75, 0.75, 0.75, 0.7)

func show_toast(msg: String) -> void:
	lbl_toast.text = msg
	toast_timer = 3.2

func update_inventory(inv: Array, selected: int) -> void:
	for i in range(4):
		var sb := slot_buttons[i]
		var entry = inv[i]
		sb.text = ("[%d] %s" % [i + 1, entry["name"]]) if entry != null else ("[%d] —" % (i + 1))
		var bg := Color(0.28, 0.44, 0.72, 0.92) if i == selected else Color(0.1, 0.12, 0.18, 0.78)
		var bd := Color(1.0, 0.85, 0.3) if i == selected else Color(1, 1, 1, 0.22)
		sb.add_theme_stylebox_override("normal", _make_style(bg, bd, 10))
	if world_ref:
		update_objectives(world_ref)

func update_objectives(w: Node) -> void:
	if not player:
		return
	if not player.has_item("blue_key") and not w.basement_power_disabled:
		lbl_objective.text = "Цель: Войди в дом (или разбей окно) и найди Синий ключ (Кухня)"
	elif not w.basement_power_disabled:
		lbl_objective.text = "Цель: Открой Кабинет на 2 этаже и отключи рубильник подвала"
	elif not player.has_item("red_key"):
		lbl_objective.text = "Цель: Забери Красный ключ в Кабинете и Монтировку в Спальне (2 эт)"
	elif not player.has_item("crowbar"):
		lbl_objective.text = "Цель: Возьми Монтировку в Спальне на 2 этаже, чтобы снять доски"
	else:
		lbl_objective.text = "Цель: Сними доски и открой дверь подвала на 1 этаже!"

func show_caught_screen() -> void:
	overlay_caught.visible = true

func show_victory_screen(elapsed_sec: float, catches: int) -> void:
	var mins := int(elapsed_sec) / 60
	var secs := int(elapsed_sec) % 60
	lbl_victory_stats.text = "Ты спустился в тайный подвал Соседа!\nВремя прохождения: %02d:%02d | Пойман раз: %d" % [mins, secs, catches]
	overlay_victory.visible = true
