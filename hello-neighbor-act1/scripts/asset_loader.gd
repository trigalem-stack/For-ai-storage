extends Node

var _glb_cache: Dictionary = {}
var _audio_cache: Dictionary = {}
var _tex_cache: Dictionary = {}

func load_glb_scene(res_path: String) -> Node3D:
	if _glb_cache.has(res_path):
		return (_glb_cache[res_path] as Node3D).duplicate()
	var bytes := FileAccess.get_file_as_bytes(res_path)
	if bytes.is_empty():
		push_warning("AssetLoader: empty or missing GLB: " + res_path)
		return null
	var doc := GLTFDocument.new()
	var state := GLTFState.new()
	var err := doc.append_from_buffer(bytes, "", state)
	if err != OK:
		push_warning("AssetLoader: GLB parse error %d for %s" % [err, res_path])
		return null
	var root := doc.generate_scene(state)
	if root == null or not (root is Node3D):
		return null
	_glb_cache[res_path] = root
	return (root as Node3D).duplicate()

func load_audio(res_path: String) -> AudioStream:
	if _audio_cache.has(res_path):
		return _audio_cache[res_path]
	var bytes := FileAccess.get_file_as_bytes(res_path)
	if bytes.is_empty():
		push_warning("AssetLoader: empty or missing audio: " + res_path)
		return null
	var ext := res_path.get_extension().to_lower()
	var stream: AudioStream = null
	if ext == "mp3":
		var mp3 := AudioStreamMP3.new()
		mp3.data = bytes
		stream = mp3
	elif ext == "ogg":
		stream = AudioStreamOggVorbis.load_from_buffer(bytes)
	elif ext == "wav":
		stream = _parse_wav(bytes)
	if stream != null:
		_audio_cache[res_path] = stream
	return stream

func _parse_wav(bytes: PackedByteArray) -> AudioStreamWAV:
	if bytes.size() < 44:
		return null
	var channels := bytes.decode_u16(22)
	var sample_rate := bytes.decode_u32(24)
	var bits := bytes.decode_u16(34)
	# Find "data" chunk
	var pos := 12
	var data_offset := 44
	var data_size := bytes.size() - 44
	while pos + 8 <= bytes.size():
		var cid := bytes.slice(pos, pos + 4).get_string_from_ascii()
		var csz := bytes.decode_u32(pos + 4)
		if cid == "data":
			data_offset = pos + 8
			data_size = mini(csz, bytes.size() - data_offset)
			break
		pos += 8 + csz
	var wav := AudioStreamWAV.new()
	wav.mix_rate = sample_rate
	wav.stereo = (channels == 2)
	wav.format = AudioStreamWAV.FORMAT_16_BITS if bits == 16 else AudioStreamWAV.FORMAT_8_BITS
	wav.data = bytes.slice(data_offset, data_offset + data_size)
	return wav

func load_texture(res_path: String) -> ImageTexture:
	if _tex_cache.has(res_path):
		return _tex_cache[res_path]
	var bytes := FileAccess.get_file_as_bytes(res_path)
	if bytes.is_empty():
		return null
	var img := Image.new()
	var err := img.load_png_from_buffer(bytes)
	if err != OK:
		return null
	var tex := ImageTexture.create_from_image(img)
	_tex_cache[res_path] = tex
	return tex

func clear_caches() -> void:
	for k in _glb_cache.keys():
		var n = _glb_cache[k]
		if is_instance_valid(n):
			n.queue_free()
	_glb_cache.clear()

func _exit_tree() -> void:
	clear_caches()
