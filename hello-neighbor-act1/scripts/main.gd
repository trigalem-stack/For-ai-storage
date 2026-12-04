extends Node3D

const PlayerController = preload("res://scripts/player_controller.gd")
const WorldBuilder = preload("res://scripts/world_builder.gd")
const MobileHUD = preload("res://scripts/mobile_hud.gd")

var player: PlayerController
var world: WorldBuilder
var hud: MobileHUD

var elapsed_time: float = 0.0
var times_caught: int = 0
var playing: bool = false

func _ready() -> void:
	world = WorldBuilder.new()
	add_child(world)

	player = PlayerController.new()
	add_child(player)

	hud = MobileHUD.new()
	add_child(hud)

	hud.player = player
	hud.world_ref = world
	hud.main_ref = self

	world.build_world(player, hud, self)
	player.reset_player(Vector3(0.0, 0.35, 22.8), 0.0)
	player.frozen = true
	if world.neighbor:
		world.neighbor.freeze_ai = true
	hud.update_inventory(player.inventory, player.selected_slot)

func _process(delta: float) -> void:
	if playing and not player.frozen:
		elapsed_time += delta

func start_game() -> void:
	playing = true
	player.frozen = false
	if world.neighbor:
		world.neighbor.freeze_ai = false
	hud.show_toast("Проникни в дом мистера Питерсона и открой подвал!")

func handle_caught() -> void:
	times_caught += 1
	player.frozen = true
	hud.show_caught_screen()

func respawn_after_catch() -> void:
	player.reset_player(Vector3(0.0, 0.35, 22.8), 0.0)
	if world.neighbor:
		world.neighbor.reset_to_patrol(Vector3(-3.5, 0.1, 0.5))
	hud.show_toast("Попробуй обойти с другого входа или отвлеки Соседа!")

func handle_victory() -> void:
	playing = false
	player.frozen = true
	if world.neighbor:
		world.neighbor.freeze_ai = true
	AudioMgr.set_chase(false)
	AudioMgr.play_sfx("key_pickup.wav", 0.0, 0.85)
	hud.show_victory_screen(elapsed_time, times_caught)
