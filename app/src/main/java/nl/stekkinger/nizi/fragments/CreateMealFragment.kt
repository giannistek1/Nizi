package nl.stekkinger.nizi.fragments

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import android.util.Log.d
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import android.webkit.URLUtil
import androidx.fragment.app.Fragment
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProviders
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.textfield.TextInputLayout
import com.squareup.picasso.Picasso
import kotlinx.coroutines.flow.collect
import nl.stekkinger.nizi.R
import nl.stekkinger.nizi.adapters.MealProductAdapter
import nl.stekkinger.nizi.classes.DiaryViewModel
import nl.stekkinger.nizi.classes.diary.Food
import nl.stekkinger.nizi.classes.diary.FoodMealComponent
import nl.stekkinger.nizi.classes.diary.Meal
import nl.stekkinger.nizi.classes.helper_classes.GeneralHelper
import nl.stekkinger.nizi.databinding.FragmentCreateMealBinding
import nl.stekkinger.nizi.repositories.FoodRepository
import java.io.ByteArrayOutputStream


class CreateMealFragment: NavigationChildFragment() {
    private var _binding: FragmentCreateMealBinding? = null
    private val binding get() = _binding!!

    private lateinit var model: DiaryViewModel
    private lateinit var mealProductAdapter: MealProductAdapter
    private lateinit var mInputMealName: EditText
    private var mMealId: Int? = null
    private var mMealName: String = ""
    private var mPhoto: String = ""
    private var importingDiary = false
    val CAMERA_REQUEST_CODE = 0

    override fun onCreateChildView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        _binding = FragmentCreateMealBinding.inflate(inflater, container, false)
        val view: View = binding.root

        setHasOptionsMenu(true)

//        requireActivity().toolbar_title.text = getString(R.string.create_meal)

        model = activity?.run {
            ViewModelProviders.of(this)[DiaryViewModel::class.java]
        } ?: throw Exception("Invalid Activity")

        // update UI with current data
        mInputMealName = view.findViewById(R.id.input_meal_name)
        mInputMealName.setText(model.getMealName())
        val photo = model.getMealPhoto()
        if (!photo.isNullOrBlank() && URLUtil.isValidUrl(photo)) {
            Picasso.get().load(photo).into(binding.imageFoodView)
        } else if (!photo.isNullOrBlank()) {
            val decodedString: ByteArray = Base64.decode(photo, Base64.DEFAULT)
            val decodedByte: Bitmap? = BitmapFactory.decodeByteArray(decodedString, 0, decodedString.size)
            if(decodedByte != null) {
                binding.imageFoodView.setImageBitmap(decodedByte)
            }
        }
        updateUI(view)



        // rv
        val mealProductRV: RecyclerView = view.findViewById(R.id.create_meal_list_recycler_view)
        mealProductRV.layoutManager = LinearLayoutManager(activity)
        // adapter
        mealProductAdapter = model.getMealProductAdapter()
        mealProductRV.adapter = mealProductAdapter
        // collect mealproducts
        val mealProducts: ArrayList<Food> = model.getMealProducts()
        if (mealProducts.count() > 0) {
            binding.createMealEmptyListText.visibility = View.GONE
        }
        // fill the adapter
        mealProductAdapter.setMealProductList(model.getMealProducts())

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // stateflows/observers
        // triggered when a meal is saved
        viewLifecycleOwner.lifecycleScope.launchWhenStarted {
            model.mealState.collect {
                when(it) {
                    is FoodRepository.MealState.Success -> {
                        val replaceFoods = model.getIsMealEdit()
                        model.setMealId(it.data.id)
                        model.setMealComponentId(it.data.food_meal_component.id)
                        model.setIsMealEdit(true)
                        model.emptyMealState()
                        model.saveMealFoods(it.data.id, replaceFoods)
                    }
                    is FoodRepository.MealState.Error -> {
                        binding.fragmentCreateMealLoader.visibility = View.GONE
                        binding.createMealSaveBtn.isEnabled = true
                        Toast.makeText(requireContext(), R.string.meal_save_error, Toast.LENGTH_LONG).show()
                        model.emptyMealState()
                    }
                    is FoodRepository.MealState.Loading -> {
                        binding.fragmentCreateMealLoader.visibility = View.VISIBLE
                    }
                    else -> {
                        binding.fragmentCreateMealLoader.visibility = View.GONE
                    }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launchWhenStarted {
            model.mealFoodState.collect {
                when (it) {
                    is FoodRepository.State.Success -> {
                        model.emptyMealFoodState()
                        model.resetMealValues()
                        model.emptyMealProducts()
                        requireFragmentManager().beginTransaction()
                            .replace(R.id.activity_main_fragment_container, AddMealFragment())
                            .commit()
                    }
                    is FoodRepository.State.Error -> {
                        binding.fragmentCreateMealLoader.visibility = View.GONE
                        binding.createMealSaveBtn.isEnabled = true
                        Toast.makeText(requireContext(), R.string.meal_save_error, Toast.LENGTH_LONG).show()
                        model.emptyMealFoodState()
                    }
                    is FoodRepository.State.Loading -> binding.fragmentCreateMealLoader.visibility = View.VISIBLE
                    else -> {}
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launchWhenStarted {
            model.diaryState.collect { state ->
                if (importingDiary) {
                    when (state) {
                        is FoodRepository.DiaryState.Success -> {
                            importingDiary = false
                            binding.fragmentCreateMealLoader.visibility = View.GONE
                            val foods = state.data.filter {
                                it.food_meal_component.foodId > 0 && it.amount > 0
                            }
                            if (foods.isEmpty()) {
                                Toast.makeText(requireContext(), R.string.diary_import_empty, Toast.LENGTH_LONG).show()
                            } else {
                                val selected = BooleanArray(foods.size)
                                val labels = foods.map {
                                    "${it.meal_time}: ${it.food_meal_component.name} (${it.amount}x)"
                                }.toTypedArray()
                                AlertDialog.Builder(requireContext())
                                    .setTitle(R.string.import_food_diary)
                                    .setMultiChoiceItems(labels, selected) { _, index, checked -> selected[index] = checked }
                                    .setPositiveButton(R.string.add) { _, _ ->
                                        foods.forEachIndexed { index, consumption ->
                                            if (selected[index]) model.importMealProduct(consumption)
                                        }
                                        binding.createMealEmptyListText.visibility =
                                            if (model.getMealProducts().isEmpty()) View.VISIBLE else View.GONE
                                        updateUI(view)
                                    }
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .show()
                            }
                        }
                        is FoodRepository.DiaryState.Error, is FoodRepository.DiaryState.Empty -> {
                            importingDiary = false
                            binding.fragmentCreateMealLoader.visibility = View.GONE
                            Toast.makeText(requireContext(), R.string.diary_import_error, Toast.LENGTH_LONG).show()
                        }
                        is FoodRepository.DiaryState.Loading -> binding.fragmentCreateMealLoader.visibility = View.VISIBLE
                    }
                }
            }
        }
        // Update UI with incoming data
//        model.selectedMeal.observe(this, Observer<Meal> { meal ->
//            if (meal != null) {
//                // set meal values in the model
//                model.setIsMealEdit(true)
//                model.setMealId(meal.id)
//                model.setMealComponentId(meal.food_meal_component.id)
//                mMealId = meal.id
//                mInputMealName.setText(meal.food_meal_component.name)
//                if (meal.food_meal_component.image_url != "" && meal.food_meal_component.image_url != null) {
//                    model.setMealPhoto(meal.food_meal_component.image_url)
//                    mPhoto = meal.food_meal_component.image_url
//                    val decodedString: ByteArray =
//                        Base64.decode(meal.food_meal_component.image_url, Base64.DEFAULT)
//                    val decodedByte: Bitmap? =
//                        BitmapFactory.decodeByteArray(decodedString, 0, decodedString.size)
//                    if (decodedByte != null) {
//                        binding.imageFoodView.setImageBitmap(decodedByte)
//                    }
//                } else {
//                    binding.imageFoodView.setImageResource(R.drawable.ic_culinary)
//                }
//                updateUI(view)
//                model.emptySelectedMeal()
//            }
//        })

        // click events
        binding.mealCameraBtn.setOnClickListener {
            val callCameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            val packageManager = activity!!.packageManager
            if(callCameraIntent.resolveActivity(packageManager) != null) {
                startActivityForResult(callCameraIntent, CAMERA_REQUEST_CODE)
            }
        }

        binding.createMealAddFood.setOnClickListener {
            // save input data when switching fragments
            model.setMealName(mInputMealName.text.toString().trim())
            if (mPhoto != "") model.setMealPhoto(mPhoto)

            requireActivity().supportFragmentManager.beginTransaction().replace(
                R.id.activity_main_fragment_container,
                CreateMealFoodFragment()
            ).addToBackStack(null).commit()
        }

        binding.fragmentCreateMealImport.setOnClickListener {
            importingDiary = true
            model.getConsumptions(model.getSelectedDate())
        }

        binding.createMealSaveBtn.setOnClickListener {
            saveMeal()
        }

    }

    private fun updateUI(view: View) {
        // get total nutrition values of the meal
        var totalKcal = 0f
        var totalProtein = 0f
        var totalPotassium = 0f
        var totalSodium = 0f
        var totalWater = 0f
        var totalFiber = 0f
        val products: ArrayList<Food> = model.getMealProducts()
        for (p: Food in products) {
            totalKcal += (p.kcal * p.amount)
            totalProtein += (p.protein * p.amount)
            totalPotassium += (p.potassium * p.amount)
            totalSodium += (p.sodium * p.amount)
            totalWater += (p.water * p.amount)
            totalFiber += (p.fiber * p.amount)
        }

        // update UI
        binding.caloriesValueMealView.text = "%.2f".format(totalKcal) + " Kcal"
        binding.fiberValueMealView.text = "%.2f".format(totalFiber) + " g"
        binding.proteinValueMealView.text = "%.2f".format(totalProtein) + " g"
        binding.waterValueMealView.text = "%.2f".format(totalWater) + "ml"
        binding.sodiumValueMealView.text = "%.2f".format(totalSodium * 1000) + " mg"
        binding.potassiumValueMealView.text = "%.2f".format(totalPotassium * 1000) + " mg"
    }

    private fun saveMeal(){
        if (!validateMealName()) {
            // validate failed
            return
        } else { // validate success
            val weightUnit = GeneralHelper.getMealWeightUnit()
            val patient = GeneralHelper.getUser().patient
            if (weightUnit == null || patient == null) {
                Toast.makeText(requireContext(), R.string.meal_save_error, Toast.LENGTH_LONG).show()
                return
            }
            // prep photo
            var photoString:String = ""
            var savedPhoto: String? = model.getMealPhoto()
            if(savedPhoto != null && savedPhoto != "") {
                photoString = savedPhoto
            }

            // get total nutrition values of the meal
            var totalKcal = 0f
            var totalProtein = 0f
            var totalPotassium = 0f
            var totalSodium = 0f
            var totalWater = 0f
            var totalFiber = 0f
            var totalPortionSize = 1f
            val products: ArrayList<Food> = model.getMealProducts()
            for (p: Food in products) {
                totalKcal += (p.kcal * p.amount)
                totalProtein += (p.protein * p.amount)
                totalPotassium += (p.potassium * p.amount)
                totalSodium += (p.sodium * p.amount)
                totalWater += (p.water * p.amount)
                totalFiber += (p.fiber * p.amount)
            }

            // create meal object
            val foodMealComponent = FoodMealComponent(
                id = model.getMealComponentId(),
                name = mMealName,
                description = "beschrijving",
                kcal = totalKcal,
                protein = totalProtein,
                potassium = totalPotassium,
                sodium = totalSodium,
                water = totalWater,
                fiber = totalFiber,
                portion_size = totalPortionSize,
                image_url = photoString,
                foodId = 0
            )

            binding.createMealSaveBtn.isEnabled = false
            if (model.getIsMealEdit()) {
                val meal = Meal(
                    id = model.getMealId(),
                    food_meal_component = foodMealComponent,
                    patient = patient,
                    weight_unit = weightUnit
                )
                model.updateMeal(meal)
            } else {
                val meal = Meal(
                    name = mMealName,
                    food_meal_component = foodMealComponent,
                    patient = patient,
                    weight_unit = weightUnit
                )
                model.createMeal(meal)
            }
        }
    }

    private fun validateMealName(): Boolean {
        mMealName = mInputMealName.text.toString().trim()
        // validate input for errors
        var succes = true
        when {
            mMealName.isEmpty() -> {
                mInputMealName.error = getString(R.string.meal_name_empty)
                succes = false }
            mMealName.length > 30 -> {
                mInputMealName.error = getString(R.string.meal_name_too_long)
                succes = false }
            else -> { mInputMealName.error = null }
        }
        return succes
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        when(requestCode) {
            CAMERA_REQUEST_CODE -> {
                if(resultCode == Activity.RESULT_OK && data != null) {
                    binding.imageFoodView.setImageBitmap(data.extras?.get("data") as Bitmap)
                    val bm: Bitmap = data.extras?.get("data") as Bitmap
                    val baos = ByteArrayOutputStream()
                    bm.compress(Bitmap.CompressFormat.JPEG, 50, baos) //bm is the bitmap object
                    val b: ByteArray = baos.toByteArray()

                    val encodedImage: String = Base64.encodeToString(b, Base64.DEFAULT)
                    model.setMealPhoto(encodedImage)
                }
            }
            else -> {
                Toast.makeText(this.activity, R.string.photo_error, Toast.LENGTH_SHORT)
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                requireActivity().supportFragmentManager.beginTransaction().replace(
                    R.id.activity_main_fragment_container,
                    AddMealFragment()
                ).commit()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }
}