extends Node

var _music_chase: AudioStreamPlayer
var _music_caught: AudioStreamPlayer
var _sfx_pool: Array[AudioStreamPlayer] = []
var _sfx_idx: int = 0
var _chase_active: bool = false
var _chase_target_db: float = -80.0

const SFX_BASE := "res://assets/audio/"

func _ready() -> void:
	_music_chase = AudioStreamPlayer.new()
	_music_chase.volume_db = -80.0
	var chase_stream := AssetLoader.load_audio(SFX_BASE + "chase.mp3")
	if chase_stream is AudioStreamMP3:
		(chase_stream as AudioStreamMP3).loop = true
	_music_chase.stream = chase_stream
	add_child(_music_chase)

	_music_caught = AudioStreamPlayer.new()
	_music_caught.volume_db = -2.0
	_music_caught.stream = AssetLoader.load_audio(SFX_BASE + "caught.mp3")
	add_child(_music_caught)

	for i in range(10):
		var p := AudioStreamPlayer.new()
		add_child(p)
		_sfx_pool.append(p)

func _process(delta: float) -> void:
	if _music_chase and _music_chase.stream:
		if _chase_active:
			if not _music_chase.playing:
				_music_chase.play()
			_music_chase.volume_db = move_toward(_music_chase.volume_db, -4.0, delta * 38.0)
		else:
			_music_chase.volume_db = move_toward(_music_chase.volume_db, -45.0, delta * 18.0)
			if _music_chase.volume_db <= -44.0 and _music_chase.playing:
				_music_chase.stop()

func set_chase(active: bool) -> void:
	_chase_active = active

func play_caught() -> void:
	_chase_active = false
	if _music_chase.playing:
		_music_chase.stop()
	if _music_caught and _music_caught.stream:
		_music_caught.play()

func play_sfx(filename: String, vol_db: float = -4.0, pitch: float = 1.0) -> void:
	var stream := AssetLoader.load_audio(SFX_BASE + filename)
	if stream == null:
		return
	var p := _sfx_pool[_sfx_idx]
	_sfx_idx = (_sfx_idx + 1) % _sfx_pool.size()
	p.stream = stream
	p.volume_db = vol_db
	p.pitch_scale = pitch
	p.play()

func play_sfx_3d(filename: String, world_pos: Vector3, listener_pos: Vector3, max_dist: float = 22.0, pitch: float = 1.0) -> void:
	var dist := world_pos.distance_to(listener_pos)
	if dist > max_dist:
		return
	var atten := clampf(1.0 - (dist / max_dist), 0.05, 1.0)
	var db := linear_to_db(atten) - 3.0
	play_sfx(filename, db, pitch)

func play_footstep(crouching: bool = false, is_neighbor: bool = false, world_pos: Vector3 = Vector3.ZERO, listener_pos: Vector3 = Vector3.ZERO) -> void:
	var idx := randi() % 4
	var fname := "footstep_%d.ogg" % idx
	var pitch := randf_range(0.92, 1.08)
	if is_neighbor:
		pitch = randf_range(0.76, 0.88)
		play_sfx_3d(fname, world_pos, listener_pos, 22.0, pitch)
	else:
		var db := -18.0 if crouching else -9.0
		play_sfx(fname, db, pitch)
